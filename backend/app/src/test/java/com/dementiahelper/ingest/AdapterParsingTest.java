package com.dementiahelper.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import com.dementiahelper.directory.DementiaType;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.Ownership;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceType;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The adapters' parsing, from recorded-shape fixtures with made-up data (src/test/resources/ingest). No network. */
class AdapterParsingTest {

    static final Map<String, Directory.PostalPlace> PLACES = Map.of(
            "43215", new Directory.PostalPlace("43215", "Franklin", "OH", new ResourceInput.Point(39.9667, -83.0102)),
            "44101", new Directory.PostalPlace("44101", "Cuyahoga", "OH", new ResourceInput.Point(41.4993, -81.6944)));
    static final Set<String> PILOT = Set.of("franklin", "delaware");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static JsonNode fixture(String name) {
        try (InputStream in = AdapterParsingTest.class.getResourceAsStream("/ingest/" + name)) {
            return JSON.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonNode study(int i) {
        return fixture("clinicaltrials-studies.json").path("studies").path(i).path("protocolSection");
    }

    @Test
    void aTrialWithAnOhioSiteIsListedLiveAtTheSiteNearestColumbus() {
        SourceAdapter.Record r = ClinicalTrialsAdapter.record(study(0), PLACES).orElseThrow();

        assertThat(r.sourceId()).isEqualTo("NCT90000001");
        assertThat(r.needsReview()).isFalse();
        ResourceInput in = r.input();
        assertThat(in.type()).isEqualTo(ResourceType.TRIAL);
        assertThat(in.name()).isEqualTo("Test Study of a Test Drug in Lewy Body Dementia");
        assertThat(in.summary()).isEqualTo("This is a made-up test study. It is not real.");
        assertThat(in.categories()).containsExactly("clinical_trial");
        assertThat(in.dementiaTypes()).containsExactly(DementiaType.LEWY_BODY);
        assertThat(in.formats()).containsExactly(Format.IN_PERSON);
        // The Columbus site (placed by its ZIP code), not Cleveland, and not the closed one.
        assertThat(in.addressLine()).isEqualTo("Test Clinic Columbus");
        assertThat(in.county()).isEqualTo("Franklin");
        assertThat(in.location()).isEqualTo(PLACES.get("43215").location());
        assertThat(in.phone()).isEqualTo("614-555-0100");
        assertThat(in.sourceUrl()).isEqualTo("https://clinicaltrials.gov/study/NCT90000001");
        assertThat(in.website()).isEqualTo(in.sourceUrl());
        // Contact names and emails are never kept.
        assertThat(in.email()).isNull();
        assertThat(in.toString()).doesNotContain("Test Coordinator", "example.org");
    }

    @Test
    void aRemoteTrialWithoutAnOhioSiteGoesToReviewAsOnline() {
        SourceAdapter.Record r = ClinicalTrialsAdapter.record(study(1), PLACES).orElseThrow();

        assertThat(r.needsReview()).isTrue();
        assertThat(r.reviewNote()).contains("remotely");
        assertThat(r.input().formats()).containsExactly(Format.ONLINE);
        assertThat(r.input().location()).isNull();
        assertThat(r.input().phone()).isEqualTo("800-555-0101");
        assertThat(r.input().dementiaTypes()).containsExactly(DementiaType.FTD);
    }

    @Test
    void mciOnlyAndOutOfStateTrialsAreSkipped() {
        assertThat(ClinicalTrialsAdapter.record(study(2), PLACES)).isEmpty();
        assertThat(ClinicalTrialsAdapter.record(study(3), PLACES)).isEmpty();
    }

    @Test
    void dementiaTypesComeFromConditions() {
        assertThat(ClinicalTrialsAdapter.dementiaTypes(List.of("Alzheimer Disease", "Vascular Dementia")))
                .containsExactly(DementiaType.ALZHEIMERS, DementiaType.VASCULAR);
        assertThat(ClinicalTrialsAdapter.dementiaTypes(List.of("Progressive Supranuclear Palsy")))
                .containsExactly(DementiaType.FTD);
        assertThat(ClinicalTrialsAdapter.dementiaTypes(List.of("Dementia"))).containsExactly(DementiaType.ALL);
        assertThat(ClinicalTrialsAdapter.DEMENTIA.matcher("Mild Cognitive Impairment").find()).isFalse();
    }

    @Test
    void aNeurologistInThePilotIsListedWithoutRanking() {
        JsonNode results = fixture("npi-results.json").path("results");
        SourceAdapter.Record r = NpiAdapter.record(results.path(0), PLACES, PILOT).orElseThrow();

        assertThat(r.sourceId()).isEqualTo("9000000001");
        ResourceInput in = r.input();
        assertThat(in.name()).isEqualTo("Test Q. McDoctor, MD");
        assertThat(in.type()).isEqualTo(ResourceType.PROVIDER);
        assertThat(in.categories()).containsExactly("specialist");
        assertThat(in.summary()).contains("Neurology").contains("not a recommendation");
        assertThat(in.addressLine()).isEqualTo("1 Test Clinic Way, Suite 100");
        assertThat(in.city()).isEqualTo("Columbus");
        assertThat(in.postalCode()).isEqualTo("43215");
        assertThat(in.county()).isEqualTo("Franklin");
        assertThat(in.phone()).isEqualTo("614-555-0100");
        assertThat(in.sourceUrl()).isEqualTo("https://npiregistry.cms.hhs.gov/provider-view/9000000001");
    }

    @Test
    void npiSkipsOtherCountiesAndSpecialties() {
        JsonNode results = fixture("npi-results.json").path("results");
        assertThat(NpiAdapter.record(results.path(1), PLACES, PILOT)).isEmpty(); // Cleveland
        assertThat(NpiAdapter.record(results.path(2), PLACES, PILOT)).isEmpty(); // dermatology
        assertThat(NpiAdapter.record(results.path(3), PLACES, PILOT).orElseThrow().input().name())
                .isEqualTo("Test Psychologist, PhD");
    }

    @Test
    void cmsRowsBecomeListingsWithOwnershipButNoRatings() {
        JsonNode rows = fixture("cms-rows.json");

        ResourceInput home = CmsAdapter.record(CmsAdapter.Dataset.NURSING_HOMES, rows.path("nursingHome"), PLACES, PILOT)
                .orElseThrow().input();
        assertThat(home.name()).isEqualTo("Test Clinic Nursing and Rehab Center");
        assertThat(home.type()).isEqualTo(ResourceType.FACILITY);
        assertThat(home.categories()).containsExactly("residential_care");
        assertThat(home.ownership()).isEqualTo(Ownership.FOR_PROFIT);
        assertThat(home.location()).isEqualTo(new ResourceInput.Point(39.96, -83.0));
        assertThat(home.phone()).isEqualTo("614-555-0100");
        assertThat(home.sourceUrl()).isEqualTo("https://www.medicare.gov/care-compare/details/nursing-home/369999?state=OH");

        ResourceInput agency = CmsAdapter.record(CmsAdapter.Dataset.HOME_HEALTH, rows.path("homeHealth"), PLACES, PILOT)
                .orElseThrow().input();
        assertThat(agency.name()).isEqualTo("Test Clinic Home Health, LLC");
        assertThat(agency.county()).isEqualTo("Franklin"); // from the ZIP code: the dataset has no county
        assertThat(agency.ownership()).isEqualTo(Ownership.NONPROFIT);
        assertThat(agency.location()).isEqualTo(PLACES.get("43215").location());

        Optional<SourceAdapter.Record> hospice = CmsAdapter.record(CmsAdapter.Dataset.HOSPICE, rows.path("hospice"), PLACES, PILOT);
        assertThat(hospice.orElseThrow().input().addressLine()).isEqualTo("3 Test Street"); // "-" suite dropped
        assertThat(hospice.get().input().ownership()).isEqualTo(Ownership.GOVERNMENT);
        assertThat(hospice.get().input().phone()).isEqualTo("614-555-0102");

        assertThat(CmsAdapter.record(CmsAdapter.Dataset.HOSPICE, rows.path("outsidePilot"), PLACES, PILOT)).isEmpty();
    }

    @Test
    void fieldCleanUps() {
        assertThat(Fields.phone("1 (614) 555-0100")).isEqualTo("614-555-0100");
        assertThat(Fields.phone("none")).isNull();
        assertThat(Fields.titleCase("MOUNT TEST OF THE VALLEY LLC")).isEqualTo("Mount Test of the Valley LLC");
        assertThat(Fields.titleCase("Already Mixed")).isEqualTo("Already Mixed");
        assertThat(Fields.ownership("VOLUNTARY NON PROFIT - RELIGIOUS AFFILIATION")).isEqualTo(Ownership.NONPROFIT);
        assertThat(Fields.ownership("PROPRIETARY")).isEqualTo(Ownership.FOR_PROFIT);
        assertThat(Fields.ownership("Unknown")).isNull();
        assertThat(Fields.zip5("43215-0001")).isEqualTo("43215");
        assertThat(Pilot.display("FRANKLIN COUNTY")).isEqualTo("Franklin");
    }

    @Test
    void bigChangesAreThePhoneZipAndAMoveOverAMile() {
        ResourceInput before = CmsAdapter.record(CmsAdapter.Dataset.NURSING_HOMES, fixture("cms-rows.json").path("nursingHome"),
                PLACES, PILOT).orElseThrow().input();
        assertThat(SyncEngine.bigChange(before, before)).isNull();
        assertThat(SyncEngine.bigChange(before, with(before, "614-555-0199", before.postalCode(), before.location())))
                .contains("phone");
        assertThat(SyncEngine.bigChange(before, with(before, "(614) 555-0100", before.postalCode(), before.location())))
                .isNull();
        assertThat(SyncEngine.bigChange(before, with(before, before.phone(), "43210", before.location()))).contains("ZIP");
        assertThat(SyncEngine.bigChange(before, with(before, before.phone(), before.postalCode(),
                new ResourceInput.Point(39.97, -83.0)))).isNull(); // under a mile
        assertThat(SyncEngine.bigChange(before, with(before, before.phone(), before.postalCode(),
                new ResourceInput.Point(40.1, -83.0)))).contains("location");
    }

    static ResourceInput with(ResourceInput r, String phone, String zip, ResourceInput.Point at) {
        return new ResourceInput(r.type(), r.name(), r.summary(), r.categories(), r.dementiaTypes(), r.formats(),
                r.market(), r.county(), at, r.addressLine(), r.city(), r.region(), zip, phone, r.website(), r.email(),
                r.hours(), r.sourceUrl(), r.ownership(), r.disclosure());
    }
}
