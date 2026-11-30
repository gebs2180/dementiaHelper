package com.dementiahelper.ingest;

import com.dementiahelper.directory.DementiaType;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Recruiting dementia trials from ClinicalTrials.gov (API v2, public, no key). One US-wide query for recruiting
 * studies on dementia conditions, filtered here by condition text because the API's search also matches studies that
 * only mention a term.
 *
 * <ul>
 *   <li>A trial with a recruiting Ohio site goes live as an in-person listing at the Ohio site nearest Columbus.
 *   <li>A trial without one, whose title or a site says participants can take part remotely, goes to review as a
 *       national online listing: whether it suits families is a person's call.
 *   <li>Everything else is skipped.
 * </ul>
 *
 * Title and summary are the registry's own text (brief title and brief summary), never rewritten. We keep the site's
 * or study's contact phone, not contact names or emails.
 */
class ClinicalTrialsAdapter implements SourceAdapter {

    static final String SOURCE = "clinicaltrials-gov";

    /** The API's condition search: broad on purpose, then narrowed by {@link #DEMENTIA}. */
    static final String CONDITION_QUERY = "dementia OR alzheimer OR \"lewy body\" OR frontotemporal"
            + " OR \"primary progressive aphasia\" OR \"progressive supranuclear palsy\" OR corticobasal";

    /** A condition that makes a study dementia-related. Mild cognitive impairment on its own does not. */
    static final Pattern DEMENTIA = Pattern.compile("(?i)dementia|alzheimer|lewy|frontotemporal|\\bftd\\b"
            + "|primary progressive aphasia|\\bppa\\b|progressive supranuclear palsy|\\bpsp\\b|corticobasal|\\bcbs\\b|\\bcbd\\b"
            + "|\\badrd\\b|major neurocognitive disorder");

    /** A study participants can join from home. */
    static final Pattern REMOTE = Pattern.compile("(?i)\\b(remote(ly)?|virtual(ly)?|online|decentrali[sz]ed|home-based"
            + "|telehealth|tele-?medicine|web-based|internet-based|app-based|smartphone)\\b");

    /** Downtown Columbus: the Ohio site nearest here is the one a listing shows. */
    static final ResourceInput.Point COLUMBUS = new ResourceInput.Point(39.9612, -82.9988);

    private static final String FIELDS = String.join(",", "NCTId", "BriefTitle", "BriefSummary", "Condition",
            "OverallStatus", "CentralContactPhone", "LocationFacility", "LocationStatus", "LocationCity",
            "LocationState", "LocationZip", "LocationCountry", "LocationGeoPoint", "LocationContactPhone");
    private static final int PAGE_SIZE = 1000;
    private static final int MAX_PAGES = 50;

    private final SourceClient client;
    private final IngestProperties.Api api;
    private final Directory directory;

    ClinicalTrialsAdapter(SourceClient client, IngestProperties properties, Directory directory) {
        this.client = client;
        this.api = properties.clinicalTrials();
        this.directory = directory;
    }

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public IngestProperties.Api api() {
        return api;
    }

    @Override
    public Fetch fetch() {
        Map<String, Directory.PostalPlace> places = directory.postalPlaces();
        Map<String, Record> records = new LinkedHashMap<>();
        int fetched = 0;
        int skipped = 0;
        String pageToken = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            UriComponentsBuilder uri = UriComponentsBuilder.fromUri(api.baseUrl()).path("/studies")
                    .queryParam("format", "json")
                    .queryParam("query.cond", CONDITION_QUERY)
                    .queryParam("query.locn", "United States")
                    .queryParam("filter.overallStatus", "RECRUITING")
                    .queryParam("fields", FIELDS)
                    .queryParam("pageSize", PAGE_SIZE);
            if (pageToken != null) {
                uri.queryParam("pageToken", pageToken);
            }
            JsonNode answer = client.get(uri.encode().build().toUri(), api.minInterval());
            JsonNode studies = answer.path("studies");
            if (!studies.isArray()) {
                throw new SourceClient.FetchException("ClinicalTrials.gov answered without a studies list", null);
            }
            for (JsonNode study : studies) {
                fetched++;
                Optional<Record> record = record(study.path("protocolSection"), places);
                if (record.isPresent()) {
                    records.putIfAbsent(record.get().sourceId(), record.get());
                } else {
                    skipped++;
                }
            }
            pageToken = Fields.text(answer, "nextPageToken");
            if (pageToken == null) {
                return new Fetch(fetched, List.copyOf(records.values()), skipped);
            }
        }
        throw new SourceClient.FetchException("ClinicalTrials.gov had more than " + MAX_PAGES + " pages", null);
    }

    /** The listing for one study, or empty when it isn't dementia-related, recruiting in Ohio or remote. */
    static Optional<Record> record(JsonNode study, Map<String, Directory.PostalPlace> places) {
        String nctId = Fields.text(study.path("identificationModule"), "nctId");
        String title = Fields.squash(Fields.text(study.path("identificationModule"), "briefTitle"));
        if (nctId == null || !nctId.matches("NCT\\d{8}") || title == null) {
            return Optional.empty();
        }
        if (!"RECRUITING".equals(Fields.text(study.path("statusModule"), "overallStatus"))) {
            return Optional.empty();
        }
        List<String> conditions = new ArrayList<>();
        study.path("conditionsModule").path("conditions").forEach(c -> conditions.add(c.asString()));
        if (conditions.stream().noneMatch(c -> DEMENTIA.matcher(c).find())) {
            return Optional.empty();
        }
        String summary = Fields.shorten(Fields.squash(Fields.text(study.path("descriptionModule"), "briefSummary")), 2000);
        String url = "https://clinicaltrials.gov/study/" + nctId;
        JsonNode contacts = study.path("contactsLocationsModule");
        String centralPhone = null;
        for (JsonNode c : contacts.path("centralContacts")) {
            centralPhone = Fields.phone(Fields.text(c, "phone"));
            if (centralPhone != null) {
                break;
            }
        }
        List<String> categories = List.of("clinical_trial");
        List<DementiaType> types = dementiaTypes(conditions);
        String name = Fields.shorten(title, 200);

        Optional<JsonNode> site = nearestOhioSite(contacts.path("locations"), places);
        if (site.isPresent()) {
            JsonNode s = site.get();
            String zip = Fields.zip5(Fields.text(s, "zip"));
            Directory.PostalPlace place = zip == null ? null : places.get(zip);
            String sitePhone = null;
            for (JsonNode c : s.path("contacts")) {
                sitePhone = Fields.phone(Fields.text(c, "phone"));
                if (sitePhone != null) {
                    break;
                }
            }
            ResourceInput input = new ResourceInput(ResourceType.TRIAL, name, summary, categories, types,
                    List.of(Format.IN_PERSON), null, place == null ? null : place.county(), location(s, place),
                    Fields.shorten(Fields.squash(Fields.text(s, "facility")), 200), Fields.text(s, "city"), "OH", zip,
                    sitePhone != null ? sitePhone : centralPhone, url, null, null, url, null, null);
            return Optional.of(Record.live(nctId, input));
        }

        boolean remote = REMOTE.matcher(title).find();
        for (JsonNode l : contacts.path("locations")) {
            remote |= isRecruiting(l) && REMOTE.matcher(String.valueOf(Fields.text(l, "facility"))).find();
        }
        if (!remote) {
            return Optional.empty();
        }
        ResourceInput input = new ResourceInput(ResourceType.TRIAL, name, summary, categories, types,
                List.of(Format.ONLINE), null, null, null, null, null, null, null, centralPhone, url, null, null, url,
                null, null);
        return Optional.of(new Record(nctId, input, true,
                "Recruiting with no Ohio site; its title or a site suggests people can take part remotely. Check the"
                        + " record says so and that families anywhere in the US can join before approving."));
    }

    /** The study's dementia types, from its conditions; ALL when they name dementia only in general. */
    static List<DementiaType> dementiaTypes(List<String> conditions) {
        TreeSet<DementiaType> types = new TreeSet<>();
        for (String raw : conditions) {
            String c = raw.toLowerCase(Locale.ROOT);
            if (c.contains("lewy") || c.contains("parkinson disease dementia") || c.contains("parkinson's disease dementia")
                    || c.contains("parkinson disease with dementia") || c.contains("parkinson's disease with dementia")) {
                types.add(DementiaType.LEWY_BODY);
            }
            if (c.contains("frontotemporal") || c.matches(".*\\b(ftd|ftld|ppa|psp|cbs|cbd)\\b.*")
                    || c.contains("primary progressive aphasia") || c.contains("progressive supranuclear palsy")
                    || c.contains("corticobasal")) {
                types.add(DementiaType.FTD);
            }
            if (c.contains("alzheimer")) {
                types.add(DementiaType.ALZHEIMERS);
            }
            if (c.contains("vascular")) {
                types.add(DementiaType.VASCULAR);
            }
            if (c.contains("mixed dementia")) {
                types.add(DementiaType.MIXED);
            }
        }
        return types.isEmpty() ? List.of(DementiaType.ALL) : List.copyOf(types);
    }

    private static Optional<JsonNode> nearestOhioSite(JsonNode locations, Map<String, Directory.PostalPlace> places) {
        List<JsonNode> ohio = new ArrayList<>();
        for (JsonNode l : locations) {
            if (isRecruiting(l) && "Ohio".equalsIgnoreCase(Fields.text(l, "state"))
                    && "United States".equals(Fields.text(l, "country"))) {
                String zip = Fields.zip5(Fields.text(l, "zip"));
                if (location(l, zip == null ? null : places.get(zip)) != null) {
                    ohio.add(l);
                }
            }
        }
        return ohio.stream().min(Comparator
                .comparingDouble((JsonNode l) -> {
                    String zip = Fields.zip5(Fields.text(l, "zip"));
                    return milesFromColumbus(location(l, zip == null ? null : places.get(zip)));
                })
                .thenComparing(l -> String.valueOf(Fields.text(l, "facility"))));
    }

    private static boolean isRecruiting(JsonNode location) {
        return "RECRUITING".equals(Fields.text(location, "status"));
    }

    /** The site's own point, else its ZIP code's. */
    private static ResourceInput.Point location(JsonNode site, Directory.PostalPlace place) {
        JsonNode geo = site.path("geoPoint");
        if (geo.path("lat").isNumber() && geo.path("lon").isNumber()) {
            return new ResourceInput.Point(geo.path("lat").asDouble(), geo.path("lon").asDouble());
        }
        return place == null ? null : place.location();
    }

    static double milesFromColumbus(ResourceInput.Point p) {
        return Geo.miles(COLUMBUS, p);
    }
}
