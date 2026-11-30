package com.dementiahelper.ingest;

import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Medicare-certified nursing homes, home health agencies and hospices in the pilot counties, from the CMS Provider
 * Data Catalog (the data behind Care Compare; public, no key). One source per dataset, so each syncs and goes stale on
 * its own. Only who and where they are: no star ratings or inspection results (we list, we don't rank).
 */
class CmsAdapter implements SourceAdapter {

    /** The datasets read, with their field names (they differ between datasets). */
    enum Dataset {
        NURSING_HOMES("cms-nursing-homes", "4pq5-n9py", ResourceType.FACILITY, "residential_care",
                "provider_name", "provider_address", null, "ownership_type", "countyparish",
                "A nursing home certified by Medicare and Medicaid. Ask whether it has a memory care unit."),
        HOME_HEALTH("cms-home-health", "6jpm-sxkc", ResourceType.PROVIDER, "home_care",
                "provider_name", "address", null, "type_of_ownership", null,
                "A home health agency certified by Medicare: skilled nursing and therapy at home, ordered by a doctor."),
        HOSPICE("cms-hospice", "yc9t-dgbk", ResourceType.PROVIDER, "hospice",
                "facility_name", "address_line_1", "address_line_2", "ownership_type", "countyparish",
                "A hospice certified by Medicare: comfort care at home or where the person lives, for the last months"
                        + " of life.");

        final String source;
        final String datasetId;
        final ResourceType type;
        final String category;
        final String nameField;
        final String addressField;
        final String address2Field;
        final String ownershipField;
        final String countyField;
        final String summary;

        Dataset(String source, String datasetId, ResourceType type, String category, String nameField,
                String addressField, String address2Field, String ownershipField, String countyField, String summary) {
            this.source = source;
            this.datasetId = datasetId;
            this.type = type;
            this.category = category;
            this.nameField = nameField;
            this.addressField = addressField;
            this.address2Field = address2Field;
            this.ownershipField = ownershipField;
            this.countyField = countyField;
            this.summary = summary;
        }
    }

    private static final int LIMIT = 500;
    private static final int MAX_ROWS = 20_000;

    private final Dataset dataset;
    private final SourceClient client;
    private final IngestProperties.Api api;
    private final Directory directory;
    private final Set<String> counties;

    CmsAdapter(Dataset dataset, SourceClient client, IngestProperties properties, Directory directory) {
        this.dataset = dataset;
        this.client = client;
        this.api = properties.cms();
        this.directory = directory;
        this.counties = Pilot.counties(properties);
    }

    @Override
    public String source() {
        return dataset.source;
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
        Integer total = null;
        for (int offset = 0; offset < MAX_ROWS; offset += LIMIT) {
            JsonNode answer = client.get(UriComponentsBuilder.fromUri(api.baseUrl())
                    .path("/datastore/query/{dataset}/0")
                    .queryParam("conditions[0][property]", "state")
                    .queryParam("conditions[0][value]", "OH")
                    .queryParam("conditions[0][operator]", "=")
                    .queryParam("limit", LIMIT)
                    .queryParam("offset", offset)
                    .queryParam("count", "true")
                    .queryParam("results", "true")
                    .encode().buildAndExpand(dataset.datasetId).toUri(), api.minInterval());
            JsonNode results = answer.path("results");
            if (!results.isArray()) {
                throw new SourceClient.FetchException("CMS " + dataset.datasetId + " answered without results", null);
            }
            if (answer.path("count").isNumber()) {
                total = answer.path("count").asInt();
            }
            for (JsonNode row : results) {
                fetched++;
                Optional<Record> record = record(dataset, row, places, counties);
                if (record.isPresent()) {
                    records.putIfAbsent(record.get().sourceId(), record.get());
                } else {
                    skipped++;
                }
            }
            if (results.size() < LIMIT) {
                if (total != null && fetched < total) {
                    throw new SourceClient.FetchException("CMS " + dataset.datasetId + " returned " + fetched + " of "
                            + total + " rows", null);
                }
                return new Fetch(fetched, List.copyOf(records.values()), skipped);
            }
        }
        throw new SourceClient.FetchException("CMS " + dataset.datasetId + " has more than " + MAX_ROWS + " Ohio rows", null);
    }

    /** The listing for one row, or empty when it is outside the pilot counties or unusable. */
    static Optional<Record> record(Dataset d, JsonNode row, Map<String, Directory.PostalPlace> places, Set<String> counties) {
        String ccn = Fields.text(row, "cms_certification_number_ccn");
        String name = Fields.titleCase(Fields.squash(Fields.text(row, d.nameField)));
        if (ccn == null || !ccn.matches("[0-9A-Z]{6,10}") || name == null || !"OH".equals(Fields.text(row, "state"))) {
            return Optional.empty();
        }
        String zip = Fields.zip5(Fields.text(row, "zip_code"));
        Directory.PostalPlace place = zip == null ? null : places.get(zip);
        String county = d.countyField == null ? null : Pilot.display(Fields.text(row, d.countyField));
        if (county == null && place != null) {
            county = place.county();
        }
        if (!Pilot.inPilot(counties, county)) {
            return Optional.empty();
        }
        ResourceInput.Point location = point(row);
        if (location == null && place != null) {
            location = place.location();
        }
        String street = Fields.titleCase(Fields.squash(Fields.text(row, d.addressField)));
        String suite = d.address2Field == null ? null : Fields.titleCase(Fields.squash(Fields.text(row, d.address2Field)));
        String addressLine = street == null ? null : Fields.shorten(suite == null ? street : street + ", " + suite, 200);
        String url = "https://www.medicare.gov/care-compare/details/" + switch (d) {
            case NURSING_HOMES -> "nursing-home/" + ccn + "?state=OH";
            case HOME_HEALTH -> "home-health/" + ccn + "?state=OH";
            case HOSPICE -> "hospice/" + ccn + "?state=OH";
        };
        ResourceInput input = new ResourceInput(d.type, Fields.shorten(name, 200), d.summary, List.of(d.category), null,
                List.of(Format.IN_PERSON), null, county, location, addressLine,
                Fields.titleCase(Fields.text(row, "citytown")), "OH", zip, Fields.phone(Fields.text(row, "telephone_number")),
                null, null, null, url, Fields.ownership(Fields.text(row, d.ownershipField)), null);
        return Optional.of(Record.live(ccn, input));
    }

    private static ResourceInput.Point point(JsonNode row) {
        String lat = Fields.text(row, "latitude");
        String lon = Fields.text(row, "longitude");
        if (lat == null || lon == null) {
            return null;
        }
        try {
            double la = Double.parseDouble(lat);
            double lo = Double.parseDouble(lon);
            return Math.abs(la) <= 90 && Math.abs(lo) <= 180 && !(la == 0 && lo == 0) ? new ResourceInput.Point(la, lo) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
