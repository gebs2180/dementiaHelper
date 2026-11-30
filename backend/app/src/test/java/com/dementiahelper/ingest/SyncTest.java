package com.dementiahelper.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestApi;
import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.ResourceStatus;
import com.dementiahelper.directory.ResourceView;
import com.dementiahelper.identity.SecurityProperties;
import com.dementiahelper.review.ProposedChanges;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Sync runs end to end against Postgres, with the HTTP client replaced by recorded-shape fixtures: what goes live,
 * what goes to review, and when listings go stale. Mostly through the CMS hospice source, whose rows are simplest.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, SyncTest.Fakes.class})
@org.testcontainers.junit.jupiter.Testcontainers(disabledWithoutDocker = true)
class SyncTest {

    private static final String HOSPICE = CmsAdapter.Dataset.HOSPICE.source;

    /** Answers requests from fixtures instead of the network. */
    static class FakeSourceClient extends SourceClient {

        volatile Function<URI, JsonNode> responder = uri -> {
            throw new FetchException("No fixture for " + uri, null);
        };
        final List<URI> requests = new ArrayList<>();

        FakeSourceClient(IngestProperties properties, JsonMapper json) {
            super(properties, json);
        }

        @Override
        JsonNode get(URI uri, Duration minInterval) {
            requests.add(uri);
            return responder.apply(uri);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        FakeSourceClient fakeSourceClient(IngestProperties properties, JsonMapper json) {
            return new FakeSourceClient(properties, json);
        }
    }

    @Autowired
    private FakeSourceClient client;
    @Autowired
    private SyncRuns runs;
    @Autowired
    private SyncWorker worker;
    @Autowired
    private Directory directory;
    @Autowired
    private ProposedChanges proposals;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private SecurityProperties security;

    @BeforeEach
    void emptyTables() {
        jdbc.sql("truncate proposed_change, sync_run, resource cascade").update();
    }

    private ObjectNode hospice(String ccn, String name, String phone) {
        ObjectNode row = (ObjectNode) AdapterParsingTest.fixture("cms-rows.json").path("hospice").deepCopy();
        row.put("cms_certification_number_ccn", ccn);
        row.put("facility_name", name);
        row.put("telephone_number", phone);
        return row;
    }

    /** The hospice dataset answers with these rows; the other datasets with none. */
    private void hospiceRows(List<ObjectNode> rows) {
        client.responder = uri -> {
            ObjectNode answer = json.createObjectNode();
            boolean hospice = uri.getPath().contains(CmsAdapter.Dataset.HOSPICE.datasetId)
                    && uri.getQuery().contains("offset=0");
            ArrayNode results = answer.putArray("results");
            if (hospice) {
                rows.forEach(results::add);
            }
            answer.put("count", uri.getPath().contains(CmsAdapter.Dataset.HOSPICE.datasetId) ? rows.size() : 0);
            return answer;
        };
    }

    private SyncRuns.Run sync(String source) {
        runs.queue(source, Instant.now());
        assertThat(worker.runQueued()).isEqualTo(1);
        return runs.list(source, 1).getFirst();
    }

    private Map<String, ResourceView> listings() {
        return directory.fromSource(HOSPICE).stream().collect(Collectors.toMap(ResourceView::sourceId, v -> v));
    }

    private List<ProposedChanges.Proposal> pending() {
        return proposals.list(ProposedChanges.Status.PENDING, 100).stream().map(ProposedChanges.Review::proposal).toList();
    }

    @Test
    void newRecordsGoLiveThenAreConfirmedOrUpdated() {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101"),
                hospice("361002", "TEST HOSPICE TWO", "6145550102")));
        SyncRuns.Run first = sync(HOSPICE);

        assertThat(first.status()).isEqualTo(SyncRuns.Status.SUCCEEDED);
        assertThat(first.fetched()).isEqualTo(2);
        assertThat(first.created()).isEqualTo(2);
        ResourceView one = listings().get("361001");
        assertThat(one.status()).isEqualTo(ResourceStatus.LIVE);
        assertThat(one.resource().name()).isEqualTo("Test Hospice One");
        assertThat(one.resource().market()).isEqualTo("columbus-oh");
        assertThat(one.lastVerifiedBy()).isNull();
        assertThat(one.sourceName()).contains("CMS");

        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101"),
                hospice("361002", "TEST HOSPICE TWO RENAMED", "6145550102")));
        SyncRuns.Run second = sync(HOSPICE);

        assertThat(second.unchanged()).isEqualTo(1);
        assertThat(second.updated()).isEqualTo(1);
        assertThat(listings().get("361002").resource().name()).isEqualTo("Test Hospice Two Renamed");
        assertThat(listings().get("361001").lastVerifiedAt()).isAfter(one.lastVerifiedAt());
        assertThat(pending()).isEmpty();
    }

    @Test
    void aChangedPhoneGoesToReviewOnceAndTheListingKeepsItsOldOne() {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));
        sync(HOSPICE);
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550199")));

        SyncRuns.Run run = sync(HOSPICE);

        assertThat(run.proposed()).isEqualTo(1);
        assertThat(listings().get("361001").resource().phone()).isEqualTo("614-555-0101");
        ProposedChanges.Proposal p = pending().getFirst();
        assertThat(p.kind()).isEqualTo(ProposedChanges.Kind.UPDATE);
        assertThat(p.proposed().phone()).isEqualTo("614-555-0199");
        assertThat(p.proposalNote()).contains("phone number");

        // The same change again isn't asked twice.
        assertThat(sync(HOSPICE).proposed()).isZero();
        assertThat(pending()).hasSize(1);
    }

    @Test
    void aRejectedChangeIsNotAskedAgainAndTheListingStaysVerified() throws Exception {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));
        sync(HOSPICE);
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550199")));
        sync(HOSPICE);
        TestApi api = new TestApi(mvc, security);
        mvc.perform(post("/api/review/proposals/" + pending().getFirst().id() + "/reject")
                        .with(api.user("auth0|reviewer", List.of("REVIEWER")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Source error\"}"))
                .andExpect(status().isOk());
        Instant before = listings().get("361001").lastVerifiedAt();

        SyncRuns.Run run = sync(HOSPICE);

        assertThat(run.proposed()).isZero();
        assertThat(pending()).isEmpty();
        ResourceView listing = listings().get("361001");
        assertThat(listing.resource().phone()).isEqualTo("614-555-0101");
        assertThat(listing.lastVerifiedAt()).isAfter(before);
    }

    @Test
    void aRecordGoneFromTheSourceIsProposedForRetirementNotRetired() {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101"),
                hospice("361002", "TEST HOSPICE TWO", "6145550102")));
        sync(HOSPICE);
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));

        SyncRuns.Run run = sync(HOSPICE);

        assertThat(run.proposed()).isEqualTo(1);
        assertThat(listings().get("361002").status()).isEqualTo(ResourceStatus.LIVE);
        assertThat(pending()).singleElement().satisfies(p -> {
            assertThat(p.kind()).isEqualTo(ProposedChanges.Kind.RETIRE);
            assertThat(p.sourceId()).isEqualTo("361002");
        });

        // It came back: the proposal is withdrawn.
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101"),
                hospice("361002", "TEST HOSPICE TWO", "6145550102")));
        sync(HOSPICE);
        assertThat(pending()).isEmpty();
    }

    @Test
    void aFailedRunMarksTheSourcesListingsStaleUntilOneSucceeds() {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));
        sync(HOSPICE);
        client.responder = uri -> {
            throw new SourceClient.FetchException("HTTP 503 from test", null);
        };

        SyncRuns.Run failed = sync(HOSPICE);

        assertThat(failed.status()).isEqualTo(SyncRuns.Status.FAILED);
        assertThat(failed.error()).contains("503");
        assertThat(failed.markedStale()).isEqualTo(1);
        assertThat(listings().get("361001").status()).isEqualTo(ResourceStatus.STALE);

        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));
        sync(HOSPICE);
        assertThat(listings().get("361001").status()).isEqualTo(ResourceStatus.LIVE);
    }

    @Test
    void listingsNotConfirmedWithinTheSourcesMaxAgeGoStale() {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101"),
                hospice("361002", "TEST HOSPICE TWO", "6145550102")));
        sync(HOSPICE);
        jdbc.sql("update resource set last_verified_at = :at where source_id = '361001'")
                .param("at", Timestamp.from(Instant.now().minus(Duration.ofDays(36)))).update();

        assertThat(worker.checkStale()).isEqualTo(1);

        assertThat(listings().get("361001").status()).isEqualTo(ResourceStatus.STALE);
        assertThat(listings().get("361002").status()).isEqualTo(ResourceStatus.LIVE);
    }

    @Test
    void aRunStuckRunningIsFailedAndItsSourceGoesStale() {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));
        sync(HOSPICE);
        runs.queue(HOSPICE, Instant.now());
        SyncRuns.Run claimed = runs.claimNext(Instant.now().minus(Duration.ofHours(3))).orElseThrow();
        jdbc.sql("update resource set last_verified_at = :at")
                .param("at", Timestamp.from(Instant.now().minus(Duration.ofHours(4)))).update();

        worker.checkStale();

        assertThat(runs.get(claimed.id()).status()).isEqualTo(SyncRuns.Status.FAILED);
        assertThat(listings().get("361001").status()).isEqualTo(ResourceStatus.STALE);
    }

    @Test
    void aReadWithFewerThanHalfTheListingsIsRefusedBeforeChangingAnything() {
        List<ObjectNode> many = IntStream.range(0, 24)
                .mapToObj(i -> hospice(String.valueOf(362000 + i), "TEST HOSPICE " + i, "614555" + (1000 + i))).toList();
        hospiceRows(many);
        sync(HOSPICE);
        hospiceRows(many.subList(0, 5));

        SyncRuns.Run run = sync(HOSPICE);

        assertThat(run.status()).isEqualTo(SyncRuns.Status.FAILED);
        assertThat(run.error()).contains("incomplete");
        assertThat(pending()).isEmpty();
        assertThat(listings().values()).allMatch(v -> v.status() == ResourceStatus.STALE);
    }

    @Test
    void trialsInOhioGoLiveAndRemoteOnesGoToReview() {
        JsonNode studies = AdapterParsingTest.fixture("clinicaltrials-studies.json");
        client.responder = uri -> studies;

        SyncRuns.Run run = sync(ClinicalTrialsAdapter.SOURCE);

        assertThat(run.status()).isEqualTo(SyncRuns.Status.SUCCEEDED);
        assertThat(run.fetched()).isEqualTo(4);
        assertThat(run.created()).isEqualTo(1);
        assertThat(run.proposed()).isEqualTo(1);
        assertThat(run.skipped()).isEqualTo(2);
        assertThat(directory.fromSource(ClinicalTrialsAdapter.SOURCE)).singleElement()
                .satisfies(v -> assertThat(v.sourceId()).isEqualTo("NCT90000001"));
        assertThat(pending()).singleElement().satisfies(p -> {
            assertThat(p.kind()).isEqualTo(ProposedChanges.Kind.CREATE);
            assertThat(p.sourceId()).isEqualTo("NCT90000002");
            assertThat(p.proposalNote()).contains("remotely");
        });
        URI request = client.requests.getLast();
        assertThat(request.getHost()).isEqualTo("clinicaltrials.gov");
        assertThat(request.getQuery()).contains("filter.overallStatus=RECRUITING");
    }

    @Test
    void aZipSearchFindsSyncedListingsNearIt() throws Exception {
        hospiceRows(List.of(hospice("361001", "TEST HOSPICE ONE", "6145550101")));
        sync(HOSPICE);

        mvc.perform(get("/api/public/resources").param("postalCode", "43215").param("category", "hospice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.local[0].name").value("Test Hospice One"));
    }

    @Test
    void adminsSeeSourcesAndQueueRuns() throws Exception {
        TestApi api = new TestApi(mvc, security);

        mvc.perform(post("/api/admin/ingest/sources/" + HOSPICE + "/runs").with(api.admin()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));
        mvc.perform(post("/api/admin/ingest/sources/" + HOSPICE + "/runs").with(api.admin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_QUEUED"));
        mvc.perform(post("/api/admin/ingest/sources/hand/runs").with(api.admin()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/admin/ingest/sources/" + HOSPICE + "/runs")
                        .with(api.user("auth0|reviewer", List.of("REVIEWER"))))
                .andExpect(status().isForbidden());

        api.get("/api/admin/ingest/sources", api.admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[?(@.source == 'cms-hospice')].activeRun.status").value("QUEUED"));
    }
}
