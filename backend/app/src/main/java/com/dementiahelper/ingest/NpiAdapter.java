package com.dementiahelper.ingest;

import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Clinicians from the NPI Registry (CMS, API 2.1, public, no key) whose taxonomy is dementia-relevant: neurology,
 * behavioral neurology, geriatric medicine, geriatric psychiatry and clinical neuropsychology, practicing in the
 * pilot counties. Individuals only (NPI-1): organizations' taxonomies say little about who sees patients.
 *
 * <p>Listed, never ranked (CLAUDE.md: no medical advice). The summary only repeats the specialty on file and says it
 * isn't an endorsement. The registry has no coordinates, so a clinician is placed at their practice ZIP code's point.
 */
class NpiAdapter implements SourceAdapter {

    static final String SOURCE = "npi-registry";

    /** The registry's search takes taxonomy descriptions, not codes; results are then kept by code. */
    static final List<String> SEARCHES = List.of("Neurology", "Behavioral Neurology & Neuropsychiatry",
            "Geriatric Medicine", "Geriatric Psychiatry", "Clinical Neuropsychologist");

    /** Taxonomy codes kept, with how a listing names them. */
    static final Map<String, String> TAXONOMIES = Map.of(
            "2084N0400X", "Neurology",
            "2084B0040X", "Behavioral neurology and neuropsychiatry",
            "207QG0300X", "Geriatric medicine (family medicine)",
            "207RG0300X", "Geriatric medicine (internal medicine)",
            "2084P0805X", "Geriatric psychiatry",
            "103G00000X", "Clinical neuropsychology",
            "103GC0700X", "Clinical neuropsychology");

    private static final int LIMIT = 200;
    /** The registry refuses skip above 1000, so one search returns at most 1200 records. */
    private static final int MAX_SKIP = 1000;

    private final SourceClient client;
    private final IngestProperties.Api api;
    private final Directory directory;
    private final Set<String> counties;

    NpiAdapter(SourceClient client, IngestProperties properties, Directory directory) {
        this.client = client;
        this.api = properties.npi();
        this.directory = directory;
        this.counties = Pilot.counties(properties);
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
        // Search by each three-digit ZIP prefix the pilot counties use, then keep the ones whose ZIP is in them.
        Set<String> prefixes = new TreeSet<>();
        places.values().stream()
                .filter(p -> "OH".equals(p.region()) && Pilot.inPilot(counties, p.county()))
                .forEach(p -> prefixes.add(p.code().substring(0, 3)));
        if (prefixes.isEmpty()) {
            throw new SourceClient.FetchException("No ZIP codes known for the pilot counties: is V7 applied?", null);
        }
        Map<String, Record> records = new LinkedHashMap<>();
        Set<String> seen = new java.util.HashSet<>();
        int fetched = 0;
        int skipped = 0;
        for (String search : SEARCHES) {
            for (String prefix : prefixes) {
                for (int skip = 0; ; skip += LIMIT) {
                    if (skip > MAX_SKIP) {
                        throw new SourceClient.FetchException("NPI search " + search + " " + prefix
                                + "* has more than " + (MAX_SKIP + LIMIT) + " results; narrow it", null);
                    }
                    JsonNode answer = client.get(UriComponentsBuilder.fromUri(api.baseUrl()).path("/")
                            .queryParam("version", "2.1")
                            .queryParam("enumeration_type", "NPI-1")
                            .queryParam("taxonomy_description", search)
                            .queryParam("state", "OH")
                            .queryParam("postal_code", prefix + "*")
                            .queryParam("limit", LIMIT)
                            .queryParam("skip", skip)
                            .encode().build().toUri(), api.minInterval());
                    if (answer.has("Errors")) {
                        throw new SourceClient.FetchException("NPI Registry refused the search " + search + ": "
                                + Fields.text(answer.path("Errors").path(0), "description"), null);
                    }
                    JsonNode results = answer.path("results");
                    for (JsonNode r : results) {
                        String npi = Fields.text(r, "number");
                        if (npi == null || !seen.add(npi)) {
                            continue;
                        }
                        fetched++;
                        Optional<Record> record = record(r, places, counties);
                        if (record.isPresent()) {
                            records.put(npi, record.get());
                        } else {
                            skipped++;
                        }
                    }
                    if (results.size() < LIMIT) {
                        break;
                    }
                }
            }
        }
        return new Fetch(fetched, List.copyOf(records.values()), skipped);
    }

    /** The listing for one clinician, or empty when their taxonomy or practice location doesn't fit. */
    static Optional<Record> record(JsonNode r, Map<String, Directory.PostalPlace> places, Set<String> counties) {
        String npi = Fields.text(r, "number");
        if (npi == null || !npi.matches("\\d{10}") || !"NPI-1".equals(Fields.text(r, "enumeration_type"))) {
            return Optional.empty();
        }
        JsonNode basic = r.path("basic");
        if (basic.has("status") && !"A".equals(Fields.text(basic, "status"))) {
            return Optional.empty();
        }
        String specialty = null;
        boolean primary = false;
        for (JsonNode t : r.path("taxonomies")) {
            String label = TAXONOMIES.get(Fields.text(t, "code"));
            boolean isPrimary = t.path("primary").asBoolean(false);
            if (label != null && (specialty == null || (isPrimary && !primary))) {
                specialty = label;
                primary = isPrimary;
            }
        }
        if (specialty == null) {
            return Optional.empty();
        }
        JsonNode address = null;
        for (JsonNode a : r.path("addresses")) {
            if ("LOCATION".equals(Fields.text(a, "address_purpose"))) {
                address = a;
            }
        }
        if (address == null || !"US".equals(Fields.text(address, "country_code"))) {
            return Optional.empty();
        }
        String zip = Fields.zip5(Fields.text(address, "postal_code"));
        Directory.PostalPlace place = zip == null ? null : places.get(zip);
        if (place == null || !"OH".equals(place.region()) || !Pilot.inPilot(counties, place.county())) {
            return Optional.empty();
        }
        String name = name(basic);
        if (name == null) {
            return Optional.empty();
        }
        String street = Fields.titleCase(Fields.squash(Fields.text(address, "address_1")));
        String suite = Fields.titleCase(Fields.squash(Fields.text(address, "address_2")));
        String addressLine = street == null ? null : Fields.shorten(suite == null ? street : street + ", " + suite, 200);
        String summary = "Specialty on file with the NPI Registry: " + specialty + ". This is the federal registry of"
                + " health care providers. Being listed here is not a recommendation and does not mean this clinician"
                + " specializes in dementia. Call to ask whether they see people with memory concerns and take your"
                + " insurance.";
        ResourceInput input = new ResourceInput(ResourceType.PROVIDER, name, summary, List.of("specialist"), null,
                List.of(Format.IN_PERSON), null, place.county(), place.location(), addressLine,
                Fields.titleCase(Fields.text(address, "city")), "OH", zip,
                Fields.phone(Fields.text(address, "telephone_number")), null, null, null,
                "https://npiregistry.cms.hhs.gov/provider-view/" + npi, null, null);
        return Optional.of(Record.live(npi, input));
    }

    /** "Jane Q. Doe, MD" from the registry's parts. */
    static String name(JsonNode basic) {
        String first = Fields.titleCase(Fields.text(basic, "first_name"));
        String last = Fields.titleCase(Fields.text(basic, "last_name"));
        if (first == null || last == null) {
            return null;
        }
        String middle = Fields.text(basic, "middle_name");
        String initial = middle == null ? "" : " " + middle.substring(0, 1).toUpperCase(Locale.ROOT) + ".";
        String suffix = Fields.text(basic, "name_suffix");
        String credential = Fields.text(basic, "credential");
        StringBuilder name = new StringBuilder(first).append(initial).append(' ').append(last);
        if (suffix != null && !suffix.equals("--")) {
            name.append(' ').append(suffix);
        }
        if (credential != null) {
            name.append(", ").append(credential.replace(".", "").toUpperCase(Locale.ROOT).replace("PHD", "PhD")
                    .replace("PSYD", "PsyD"));
        }
        return Fields.shorten(name.toString(), 200);
    }
}
