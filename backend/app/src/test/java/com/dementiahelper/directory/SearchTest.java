package com.dementiahelper.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestListings;
import com.dementiahelper.TestcontainersConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Public search, in a made-up market of its own so other tests' listings don't interfere. Places are made up too:
 * a fake ZIP code row with coordinates near Columbus.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class SearchTest {

    // Roughly downtown Columbus, and points about 5 and 40 miles north of it.
    private static final ResourceInput.Point CENTER = new ResourceInput.Point(39.9612, -82.9988);
    private static final ResourceInput.Point NEAR = new ResourceInput.Point(40.0335, -82.9988);
    private static final ResourceInput.Point FAR = new ResourceInput.Point(40.5400, -82.9988);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private Directory directory;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    private final String market = "test-" + UUID.randomUUID().toString().substring(0, 8);

    private ResourceView add(ResourceType type, String name, String category, List<DementiaType> types,
                             List<Format> formats, String market, String county, ResourceInput.Point at) {
        return directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.place(type, name, category, types, formats, market, county, at, Ownership.FOR_PROFIT,
                        "Test disclosure"), null);
    }

    private JsonNode search(MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static List<String> names(JsonNode listings) {
        List<String> names = new ArrayList<>();
        listings.forEach(n -> names.add(n.get("name").asString()));
        return names;
    }

    @Test
    void filtersByCategoryDementiaTypeAndCounty() throws Exception {
        add(ResourceType.SUPPORT_GROUP, "Test LBD Group", "support_group", List.of(DementiaType.LEWY_BODY),
                List.of(Format.IN_PERSON), market, "Test County", null);
        add(ResourceType.SUPPORT_GROUP, "Test All Types Group", "support_group", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, "Other County", null);
        add(ResourceType.SUPPORT_GROUP, "Test FTD Group", "support_group", List.of(DementiaType.FTD),
                List.of(Format.IN_PERSON), market, "Test County", null);
        add(ResourceType.PROVIDER, "Test Respite Provider", "respite", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, "Test County", null);

        JsonNode lbd = search(get("/api/public/resources").param("market", market)
                .param("category", "support_group").param("dementiaType", "LEWY_BODY"));
        // General resources show for every type (CLAUDE.md, decisions).
        assertThat(names(lbd.get("local"))).containsExactlyInAnyOrder("Test LBD Group", "Test All Types Group");

        assertThat(lbd.get("localForType").asInt()).isEqualTo(1);

        JsonNode county = search(get("/api/public/resources").param("market", market).param("county", "Test County"));
        assertThat(names(county.get("local"))).containsExactlyInAnyOrder("Test LBD Group", "Test FTD Group",
                "Test Respite Provider");
    }

    @Test
    void listingsForTheChosenDementiaTypeComeBeforeGeneralOnesAndPageInThatOrder() throws Exception {
        add(ResourceType.SUPPORT_GROUP, "Test A General Group", "support_group", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, null);
        add(ResourceType.SUPPORT_GROUP, "Test B General Group", "support_group", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, null);
        add(ResourceType.SUPPORT_GROUP, "Test Z LBD Group", "support_group",
                List.of(DementiaType.ALZHEIMERS, DementiaType.LEWY_BODY), List.of(Format.IN_PERSON), market, null, null);
        add(ResourceType.SUPPORT_GROUP, "Test Y FTD Group", "support_group", List.of(DementiaType.FTD),
                List.of(Format.IN_PERSON), market, null, null);

        JsonNode all = search(get("/api/public/resources").param("market", market).param("dementiaType", "LEWY_BODY"));
        assertThat(names(all.get("local")))
                .containsExactly("Test Z LBD Group", "Test A General Group", "Test B General Group");
        assertThat(all.get("localTotal").asInt()).isEqualTo(3);
        assertThat(all.get("localForType").asInt()).isEqualTo(1);

        JsonNode second = search(get("/api/public/resources").param("market", market).param("dementiaType", "LEWY_BODY")
                .param("limit", "2").param("offset", "2"));
        assertThat(names(second.get("local"))).containsExactly("Test B General Group");

        JsonNode noType = search(get("/api/public/resources").param("market", market));
        assertThat(names(noType.get("local")).getFirst()).isEqualTo("Test A General Group");
        assertThat(noType.get("localForType").asInt()).isZero();
    }

    @Test
    void sortsByDistanceFromAZipCodeAndDropsWhatIsTooFar() throws Exception {
        String zip = String.format("%05d", (int) (Math.random() * 90000) + 1);
        jdbc.sql("""
                        insert into postal_code (code, location, source) values (:code,
                          ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography, 'test') on conflict (code) do update
                          set location = excluded.location
                        """)
                .param("code", zip).param("lng", CENTER.longitude()).param("lat", CENTER.latitude()).update();
        add(ResourceType.FACILITY, "Test Far Facility", "residential_care", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, FAR);
        add(ResourceType.FACILITY, "Test Near Facility", "residential_care", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, NEAR);
        add(ResourceType.FACILITY, "Test Center Facility", "residential_care", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, CENTER);
        add(ResourceType.FACILITY, "Test Unplaced Facility", "residential_care", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, null);

        JsonNode result = search(get("/api/public/resources").param("market", market).param("postalCode", zip));
        assertThat(names(result.get("local")))
                .containsExactly("Test Center Facility", "Test Near Facility", "Test Unplaced Facility");
        assertThat(result.at("/local/0/distanceMiles").asDouble()).isEqualTo(0.0);
        assertThat(result.at("/local/1/distanceMiles").asDouble()).isBetween(4.5, 5.5);
        assertThat(result.at("/local/2/distanceMiles").isNull()).isTrue();

        JsonNode wide = search(get("/api/public/resources").param("market", market).param("postalCode", zip)
                .param("radiusMiles", "50"));
        assertThat(names(wide.get("local"))).contains("Test Far Facility");

        JsonNode byPoint = search(get("/api/public/resources").param("market", market)
                .param("latitude", String.valueOf(CENTER.latitude())).param("longitude", String.valueOf(CENTER.longitude())));
        assertThat(names(byPoint.get("local")).getFirst()).isEqualTo("Test Center Facility");
    }

    @Test
    void refusesUnknownZipCodesAndBadParameters() throws Exception {
        mvc.perform(get("/api/public/resources").param("postalCode", "00000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_POSTAL_CODE"));
        mvc.perform(get("/api/public/resources").param("postalCode", "4321")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/public/resources").param("radiusMiles", "500").param("latitude", "40").param("longitude", "-83"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/public/resources").param("latitude", "40")).andExpect(status().isBadRequest());
    }

    @Test
    void nationalListingsShowForEveryoneWithSourceAndLastVerified() throws Exception {
        String name = "AAA Test Legal Line " + UUID.randomUUID();
        ResourceView line = add(ResourceType.HELPLINE, name, "legal", List.of(DementiaType.ALL), List.of(Format.PHONE),
                null, null, null);

        JsonNode result = search(get("/api/public/resources").param("market", market).param("category", "legal"));
        assertThat(names(result.get("local"))).isEmpty();
        JsonNode found = null;
        for (JsonNode n : result.get("national")) {
            if (n.get("name").asString().equals(name)) {
                found = n;
            }
        }
        assertThat(found).isNotNull();
        assertThat(found.at("/source/code").asString()).isEqualTo("hand");
        assertThat(found.at("/source/name").asString()).isNotBlank();
        assertThat(found.get("lastVerifiedAt").isNull()).isFalse();
        assertThat(found.get("mayBeOutOfDate").asBoolean()).isFalse();
        // Ownership and disclosure are data only: no listing policy yet (CLAUDE.md, defaults to confirm).
        assertThat(found.get("ownership").asString()).isEqualTo("FOR_PROFIT");
        assertThat(found.get("disclosure").asString()).isEqualTo("Test disclosure");
        assertThat(found.at("/categories/0/label").asString()).isEqualTo("Legal help");

        mvc.perform(get("/api/public/resources/" + line.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source.code").value("hand"))
                .andExpect(jsonPath("$.lastVerifiedAt").exists());
    }

    @Test
    void draftsAndRetiredListingsNeverShow() throws Exception {
        ResourceView retired = add(ResourceType.SUPPORT_GROUP, "Test Retired Group", "support_group",
                List.of(DementiaType.ALL), List.of(Format.IN_PERSON), market, null, null);
        directory.retire(retired.id(), retired.version());
        UUID draft = UUID.randomUUID();
        jdbc.sql("""
                        insert into resource (id, source, source_id, type, name, dementia_types, formats, market,
                          status, created_at, updated_at)
                        values (:id, 'hand', :sourceId, 'SUPPORT_GROUP', 'Test Draft Group', '{ALL}',
                          '{IN_PERSON}', :market, 'DRAFT', now(), now());
                        insert into resource_category (resource_id, category) values (:id, 'support_group')
                        """)
                .param("id", draft).param("sourceId", draft.toString()).param("market", market).update();

        JsonNode result = search(get("/api/public/resources").param("market", market));
        assertThat(names(result.get("local"))).doesNotContain("Test Retired Group", "Test Draft Group");
        mvc.perform(get("/api/public/resources/" + draft)).andExpect(status().isNotFound());
        mvc.perform(get("/api/public/resources/" + retired.id())).andExpect(status().isNotFound());
    }

    @Test
    void findsByPartOfTheNameOrSummaryInAnyCaseAndPagesTheResults() throws Exception {
        directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(), TestListings.with(
                TestListings.place(ResourceType.PROGRAM, "Test Pro Seniors Legal Aid", "legal", List.of(DementiaType.ALL),
                        List.of(Format.IN_PERSON), market, null, null, null, null), "Free legal help for older adults"), null);
        add(ResourceType.PROGRAM, "Test O’Brien Caregiver Center", "respite", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, null);
        add(ResourceType.PROGRAM, "Test Other Program", "respite", List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null, null);

        assertThat(names(search(get("/api/public/resources").param("market", market).param("q", "pro sen")).get("local")))
                .containsExactly("Test Pro Seniors Legal Aid");
        assertThat(names(search(get("/api/public/resources").param("market", market).param("q", "PRO SENIORS")).get("local")))
                .containsExactly("Test Pro Seniors Legal Aid");
        assertThat(names(search(get("/api/public/resources").param("market", market).param("q", "older ADULTS")).get("local")))
                .containsExactly("Test Pro Seniors Legal Aid");
        assertThat(names(search(get("/api/public/resources").param("market", market).param("q", "o'brien")).get("local")))
                .containsExactly("Test O’Brien Caregiver Center");
        assertThat(names(search(get("/api/public/resources").param("market", market).param("q", "obrien")).get("local")))
                .containsExactly("Test O’Brien Caregiver Center");
        // Wildcards are taken literally.
        assertThat(search(get("/api/public/resources").param("market", market).param("q", "%_")).get("local")).isEmpty();
        mvc.perform(get("/api/public/resources").param("q", "x".repeat(101))).andExpect(status().isBadRequest());

        // Several categories at once, a page at a time, with the total.
        JsonNode first = search(get("/api/public/resources").param("market", market)
                .param("category", "legal").param("category", "respite").param("limit", "2"));
        assertThat(first.get("localTotal").asInt()).isEqualTo(3);
        assertThat(names(first.get("local"))).containsExactly("Test O’Brien Caregiver Center", "Test Other Program");
        JsonNode second = search(get("/api/public/resources").param("market", market)
                .param("category", "legal").param("category", "respite").param("limit", "2").param("offset", "2"));
        assertThat(names(second.get("local"))).containsExactly("Test Pro Seniors Legal Aid");
        assertThat(second.get("localTotal").asInt()).isEqualTo(3);
    }

    @Test
    void categoryCountsLeaveOutCategoriesWithNothingFamiliesCanSee() throws Exception {
        String code = "test_" + UUID.randomUUID().toString().substring(0, 8).replace("-", "");
        jdbc.sql("insert into category (code, label, sort_order) values (:code, 'Test Category', "
                        + "(select max(sort_order) + 1 from category))")
                .param("code", code).update();
        try {
            add(ResourceType.PROGRAM, "Test Elsewhere Program", code, List.of(DementiaType.ALL),
                    List.of(Format.IN_PERSON), market, null, null);
            assertThat(counts()).doesNotContainKey(code);

            ResourceView national = add(ResourceType.HELPLINE, "Test Category Line", code, List.of(DementiaType.ALL),
                    List.of(Format.PHONE), null, null, null);
            ResourceView local = add(ResourceType.PROGRAM, "Test Local Program", code, List.of(DementiaType.ALL),
                    List.of(Format.IN_PERSON), "columbus-oh", null, null);
            JsonNode count = counts().get(code);
            assertThat(count.get("local").asInt()).isEqualTo(1);
            assertThat(count.get("national").asInt()).isEqualTo(1);
            assertThat(count.get("label").asString()).isEqualTo("Test Category");

            directory.retire(national.id(), national.version());
            directory.retire(local.id(), local.version());
            assertThat(counts()).doesNotContainKey(code);
        } finally {
            jdbc.sql("delete from resource_category where category = :code").param("code", code).update();
            jdbc.sql("delete from category where code = :code").param("code", code).update();
        }
    }

    private java.util.Map<String, JsonNode> counts() throws Exception {
        java.util.Map<String, JsonNode> byCode = new java.util.HashMap<>();
        search(get("/api/public/category-counts")).forEach(n -> byCode.put(n.get("code").asString(), n));
        return byCode;
    }
}
