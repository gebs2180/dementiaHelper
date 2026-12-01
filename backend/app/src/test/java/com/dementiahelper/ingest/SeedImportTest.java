package com.dementiahelper.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestApi;
import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.directory.DementiaType;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.ResourceView;
import com.dementiahelper.identity.SecurityProperties;
import com.dementiahelper.review.ProposedChanges;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/** The seed list goes to the review queue, never live; bad rows are reported and skipped; running it twice is safe. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@org.testcontainers.junit.jupiter.Testcontainers(disabledWithoutDocker = true)
class SeedImportTest {

    private static final String HEADER = "name,category,dementia_types,ownership,disclosure,phone,url,address,county,"
            + "national,hours,cost,description_plain,source_url,verified_on,status,notes\n";
    private static final String GROUP = "Test Support Group,support_group,lbd;pdd,nonprofit,,614-555-0100,"
            + "https://example.org/group,\"100 Test St, Columbus, OH 43215\",Franklin,no,\"Tue 1pm\",Free,"
            + "\"A test group for families.\",https://example.org/group,2026-11-02,verified,\"Notes, with a comma\"\n";
    private static final String HELPLINE = "Test Helpline,helpline,lbd;pdd;all,government,,800-555-0100,"
            + "https://example.org/line,,,yes,24/7,,\"Call any time, or chat online.\",https://example.org/line,"
            + "2026-11-03,changed,\"Phone differs from the handout\"\n";
    private static final String BAD_ROWS = ""
            + "Test Not Found Program,respite,all,,,,,,Franklin,no,,,,https://example.org/nf,2026-11-03,not-found,\n"
            + "Test Bad Type Group,support_group,martian,,,614-555-0101,,,,yes,,,,https://example.org/bt,2026-11-03,verified,\n"
            + "Test Bad Category,not_a_category,all,,,614-555-0102,,,,yes,,,,https://example.org/bc,2026-11-03,verified,\n"
            + "Test No Way In,respite,all,,,,,,,yes,,,,https://example.org/nw,2026-11-03,verified,\n"
            + "Test Bad Date,respite,all,,,614-555-0103,,,,yes,,,,https://example.org/bd,30/11/2026,verified,\n"
            + "Test Support Group,support_group,all,,,614-555-0104,,,,yes,,,,https://example.org/dup,2026-11-03,verified,\n"
            + "Test Short Row,respite,all\n";

    @Autowired
    private SeedImport seedImport;
    @Autowired
    private ProposedChanges proposals;
    @Autowired
    private Directory directory;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private SecurityProperties security;

    private TestApi api;

    @BeforeEach
    void emptyTables() {
        jdbc.sql("truncate proposed_change, sync_run, resource cascade").update();
        api = new TestApi(mvc, security);
    }

    private Map<String, ProposedChanges.Proposal> pending() {
        return proposals.pendingFromSource(SeedImport.SOURCE).values().stream()
                .collect(Collectors.toMap(p -> p.proposed().name(), p -> p));
    }

    @Test
    void verifiedAndChangedRowsBecomeProposalsAndBadRowsAreSkippedWithAReason() {
        SeedImport.Result result = seedImport.run(HEADER + GROUP + HELPLINE + BAD_ROWS, false);

        assertThat(result.rows()).isEqualTo(9);
        assertThat(result.proposed()).isEqualTo(2);
        assertThat(result.skipped()).extracting(SeedImport.Skip::name).containsExactly("Test Not Found Program",
                "Test Bad Type Group", "Test Bad Category", "Test No Way In", "Test Bad Date", "Test Support Group",
                "Test Short Row");
        assertThat(result.skipped()).extracting(SeedImport.Skip::reason).satisfiesExactly(
                r -> assertThat(r).startsWith("not-found"),
                r -> assertThat(r).contains("martian"),
                r -> assertThat(r).contains("not_a_category"),
                r -> assertThat(r).contains("no phone, address or website"),
                r -> assertThat(r).contains("verified_on"),
                r -> assertThat(r).contains("same name"),
                r -> assertThat(r).contains("columns"));
        assertThat(result.skipped().getFirst().line()).isEqualTo(4);
        assertThat(directory.fromSource(SeedImport.SOURCE)).isEmpty();

        Map<String, ProposedChanges.Proposal> pending = pending();
        ProposedChanges.Proposal group = pending.get("Test Support Group");
        assertThat(group.kind()).isEqualTo(ProposedChanges.Kind.CREATE);
        assertThat(group.proposedBy()).isNull();
        assertThat(group.verifiedAt()).isEqualTo(Instant.parse("2026-11-02T05:00:00Z"));
        assertThat(group.proposed().sourceUrl()).isEqualTo("https://example.org/group");
        assertThat(group.proposed().dementiaTypes()).containsExactly(DementiaType.LEWY_BODY);
        assertThat(group.proposed().formats()).containsExactlyInAnyOrder(Format.IN_PERSON, Format.PHONE);
        assertThat(group.proposed().market()).isEqualTo("columbus-oh");
        assertThat(group.proposed().county()).isEqualTo("Franklin");
        assertThat(group.proposed().addressLine()).isEqualTo("100 Test St");
        assertThat(group.proposed().postalCode()).isEqualTo("43215");
        assertThat(group.proposed().location()).isNotNull();
        assertThat(group.proposed().summary()).isEqualTo("A test group for families. Cost: Free.");
        assertThat(group.proposalNote()).contains("verified", "2026-11-02", "Notes, with a comma");

        ProposedChanges.Proposal helpline = pending.get("Test Helpline");
        assertThat(helpline.proposed().market()).isNull();
        assertThat(helpline.proposed().dementiaTypes()).containsExactly(DementiaType.ALL);
        assertThat(helpline.proposed().formats()).containsExactlyInAnyOrder(Format.PHONE, Format.ONLINE);
        assertThat(helpline.proposalNote()).contains("lbd;pdd;all", "changed");
    }

    @Test
    void runningAgainProposesNothingNewAndRejectedOrListedRowsStayOut() throws Exception {
        seedImport.run(HEADER + GROUP + HELPLINE, false);
        SeedImport.Result again = seedImport.run(HEADER + GROUP + HELPLINE, false);
        assertThat(again.proposed()).isZero();
        assertThat(again.alreadyPending()).isEqualTo(2);

        Map<String, ProposedChanges.Proposal> pending = pending();
        mvc.perform(post("/api/review/proposals/" + pending.get("Test Helpline").id() + "/reject")
                        .with(api.user("auth0|reviewer", List.of("REVIEWER")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Test rejection\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/review/proposals/" + pending.get("Test Support Group").id() + "/approve")
                        .with(api.user("auth0|reviewer", List.of("REVIEWER")))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        ResourceView live = directory.fromSource(SeedImport.SOURCE).getFirst();
        assertThat(live.resource().name()).isEqualTo("Test Support Group");
        assertThat(live.lastVerifiedAt()).isEqualTo(Instant.parse("2026-11-02T05:00:00Z"));

        SeedImport.Result third = seedImport.run(HEADER + GROUP + HELPLINE, false);
        assertThat(third.proposed()).isZero();
        assertThat(third.alreadyListed()).isEqualTo(1);
        assertThat(third.rejectedBefore()).isEqualTo(1);

        // A row fixed in the file after a rejection comes back for review.
        SeedImport.Result fixed = seedImport.run(HEADER + HELPLINE.replace("800-555-0100", "800-555-0199"), false);
        assertThat(fixed.proposed()).isEqualTo(1);
        assertThat(pending()).containsOnlyKeys("Test Helpline");
    }

    @Test
    void aChangedRowReplacesItsPendingProposal() {
        seedImport.run(HEADER + GROUP, false);
        SeedImport.Result changed = seedImport.run(HEADER + GROUP.replace("Tue 1pm", "Wed 2pm"), false);
        assertThat(changed.proposed()).isEqualTo(1);
        assertThat(changed.replaced()).isEqualTo(1);
        assertThat(pending().get("Test Support Group").proposed().hours()).isEqualTo("Wed 2pm");
    }

    @Test
    void onlyAdminsCanImportAndADryRunChangesNothing() throws Exception {
        mvc.perform(post("/api/admin/ingest/seed-import").with(api.user("auth0|reviewer", List.of("REVIEWER")))
                        .contentType("text/csv").content(HEADER + GROUP))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/ingest/seed-import?dryRun=true").with(api.admin())
                        .contentType("text/csv").content(HEADER + GROUP + BAD_ROWS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.proposed").value(1))
                .andExpect(jsonPath("$.skipped.length()").value(7));
        assertThat(pending()).isEmpty();
        mvc.perform(post("/api/admin/ingest/seed-import").with(api.admin())
                        .contentType("text/csv").content("just,some,columns\n1,2,3\n"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theRealSeedFileParses() throws Exception {
        Path file = Path.of("../../docs/research/seed-verified.csv");
        if (!Files.exists(file)) {
            return;
        }
        SeedImport.Result result = seedImport.run(Files.readString(file), true);
        assertThat(result.rows()).isEqualTo(result.proposed() + result.skipped().size());
        assertThat(result.skipped()).allSatisfy(s -> assertThat(s.reason()).startsWith("not-found"));
    }
}
