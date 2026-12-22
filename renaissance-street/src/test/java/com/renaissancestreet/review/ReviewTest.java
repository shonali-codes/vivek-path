package com.renaissancestreet.review;

import static com.renaissancestreet.support.Database.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.renaissancestreet.account.Account;
import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.review.ReviewDesk.Outcome;
import com.renaissancestreet.support.Database;
import com.renaissancestreet.support.SignedIn;
import com.renaissancestreet.video.VideoStorage;
import com.renaissancestreet.web.Pages;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReviewTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired AccountRepository accounts;
    @Autowired ReviewDesk desk;
    @MockitoSpyBean VideoStorage videos;

    Account admin;
    Account artist;
    long work;

    @BeforeEach
    void aWorkIsWaiting() {
        Database.clear(jdbc);
        admin = accounts.signIn("admin", "admin@example.com", "Meera");
        jdbc.sql("UPDATE users SET is_admin = true").update();
        artist = accounts.signIn("artist", "artist@example.com", "Asha");
        accounts.becomeArtist(artist.id());
        jdbc.sql("UPDATE artists SET gallery_name = 'River & Ink', username = 'asha'").update();
        work = addWork("Low Water", "pending");
    }

    // Who may review

    @ParameterizedTest
    @ValueSource(strings = {"/admin/reviews", "/admin/audit", "/admin/anything"})
    void onlyAdminsGetIn(String path) throws Exception {
        mvc.perform(get(path)).andExpect(redirectedUrl("/"));
        mvc.perform(get(path).with(SignedIn.as(artist))).andExpect(status().isForbidden());
    }

    @Test
    void artistsCannotApproveTheirOwnWorkByPostingDirectly() throws Exception {
        decide(artist, "approve", 0).andExpect(status().isForbidden());

        assertThat(workStatus()).isEqualTo("pending");
    }

    @Test
    void losingTheRoleTakesEffectAtOnce() throws Exception {
        open("/admin/reviews").andExpect(status().isOk());
        jdbc.sql("UPDATE users SET is_admin = false").update();

        open("/admin/reviews").andExpect(status().isForbidden());
    }

    @Test
    void signingInAgainKeepsTheAdminRoleAndOnlyAdminsSeeTheLink() throws Exception {
        accounts.signIn("admin", "admin@example.com", "Meera");

        open("/home").andExpect(content().string(containsString("/admin/reviews")));
        mvc.perform(get("/home").with(SignedIn.as(artist)))
                .andExpect(content().string(not(containsString("/admin"))));
    }

    // The queue

    @Test
    void queueHoldsOnlyPendingWorksOldestFirstOnNumberedPages() throws Exception {
        addWork("A draft", "draft");
        for (int n = 2; n <= Pages.SIZE + 1; n++) {
            addWork("Waiting " + n + ".", "pending");
        }

        String first = open("/admin/reviews").andReturn().getResponse().getContentAsString();
        assertThat(first).contains("Low Water", "Waiting 24.", "href=\"/admin/reviews?page=2\"")
                .doesNotContain("A draft", "Waiting 25.");
        assertThat(first.indexOf("Low Water")).isLessThan(first.indexOf("Waiting 2."));
        open("/admin/reviews?page=2").andExpect(content().string(containsString("Waiting 25.")));
        open("/admin/reviews?page=3").andExpect(status().isNotFound());
    }

    @Test
    void reviewerSeesTheNotesAndTheVideo() throws Exception {
        doReturn(Optional.of(URI.create("https://iframe.mediadelivery.net/embed/42/x?autoplay=false")))
                .when(videos).privatePlayer(any());

        open("/admin/reviews/" + work)
                .andExpect(content().string(containsString("About &lt;water&gt;")))
                .andExpect(content().string(containsString("src=\"https://iframe.mediadelivery.net/embed/42/x?autoplay=false\"")))
                .andExpect(header().string("Content-Security-Policy",
                        containsString("frame-src https://iframe.mediadelivery.net")));
        open("/home").andExpect(header().string("Content-Security-Policy", not(containsString("mediadelivery"))));
    }

    @Test
    void draftsCannotBeOpenedOrApproved() throws Exception {
        long draft = addWork("A draft", "draft");

        open("/admin/reviews/" + draft).andExpect(redirectedUrl("/admin/reviews?notice=handled"));
        assertThat(desk.approve(admin.id(), draft, 0, null)).isEqualTo(Outcome.NO_LONGER_WAITING);
    }

    // Approving

    @Test
    void approvalRecordsTimePolicyReviewAndAudit() throws Exception {
        decide(admin, "approve", 0).andExpect(redirectedUrl("/admin/reviews"));

        assertThat(workStatus()).isEqualTo("approved");
        assertThat(count(jdbc, "works WHERE approved_at IS NOT NULL AND policy_version = 'draft-1'")).isEqualTo(1);
        assertThat(count(jdbc, "reviews WHERE action = 'approve' AND reviewer_id = " + admin.id())).isEqualTo(1);
        assertThat(audit()).containsExactly("work.approved work " + work + " under policy draft-1");
        open("/admin/audit").andExpect(content().string(containsString("Meera")));
    }

    @Test
    void aNewPolicyAppliesToNewApprovalsOnly() {
        desk.approve(admin.id(), work, 0, null);
        jdbc.sql("INSERT INTO policy_versions (version, effective_from) VALUES ('2', now()), ('3', now() + INTERVAL '1 day')")
                .update();
        long later = addWork("Later", "pending");
        desk.approve(admin.id(), later, 0, null);

        assertThat(jdbc.sql("SELECT policy_version FROM works ORDER BY id").query(String.class).list())
                .containsExactly("draft-1", "2");
    }

    @Test
    void approvalIsPermanent() throws Exception {
        desk.approve(admin.id(), work, 0, null);

        decide(admin, "feedback", 1, "note", "Changed my mind")
                .andExpect(redirectedUrl("/admin/reviews?notice=handled"));

        assertThat(workStatus()).isEqualTo("approved");
        assertThat(audit()).hasSize(1);
    }

    @Test
    void theDatabaseItselfRefusesAnApprovalWithoutItsRecord() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE works SET status = 'approved'").update())
                .hasMessageContaining("approval_is_recorded");
    }

    @Test
    void uncheckedYouTubeHandleBlocksApprovalUntilConfirmed() throws Exception {
        jdbc.sql("UPDATE artists SET youtube_handle = 'AshaPaints'").update();

        decide(admin, "approve", 0).andExpect(content().string(containsString("Check the YouTube handle")));
        // The artist changed it after the reviewer looked.
        decide(admin, "approve", 0, "confirmedHandle", "OldHandle").andExpect(status().isOk());
        assertThat(workStatus()).isEqualTo("pending");
        assertThat(audit()).isEmpty();

        decide(admin, "approve", 0, "confirmedHandle", "AshaPaints").andExpect(redirectedUrl("/admin/reviews"));
        assertThat(workStatus()).isEqualTo("approved");
        assertThat(audit()).hasSize(2).first().asString().startsWith("youtube_handle.checked");

        // Checked once, it isn't asked about again.
        assertThat(desk.approve(admin.id(), addWork("Second", "pending"), 0, null)).isEqualTo(Outcome.DONE);
    }

    // Feedback

    @Test
    void feedbackReachesTheArtistAndIsAudited() throws Exception {
        decide(admin, "feedback", 0, "note", " Say more about the ending. ").andExpect(redirectedUrl("/admin/reviews"));

        assertThat(workStatus()).isEqualTo("feedback");
        assertThat(audit()).containsExactly("work.feedback work " + work);
        mvc.perform(get("/studio/works/" + work).with(SignedIn.as(artist)))
                .andExpect(content().string(containsString(">Say more about the ending.<")));
    }

    @Test
    void feedbackNeedsANote() throws Exception {
        decide(admin, "feedback", 0, "note", "  ").andExpect(content().string(containsString("Tell the artist")));
        decide(admin, "feedback", 0, "note", "x".repeat(2001)).andExpect(content().string(containsString("2,000")));

        assertThat(workStatus()).isEqualTo("pending");
    }

    @Test
    void aPageFromBeforeTheWorkWasResubmittedCannotApproveIt() throws Exception {
        desk.sendFeedback(admin.id(), work, 0, "Say more.");
        jdbc.sql("UPDATE works SET status = 'pending', context_note = 'Something else'").update();

        decide(admin, "approve", 0).andExpect(redirectedUrl("/admin/reviews?notice=handled"));
        assertThat(workStatus()).isEqualTo("pending");

        open("/admin/reviews/" + work).andExpect(content().string(containsString("Say more.")));
        decide(admin, "approve", 1).andExpect(redirectedUrl("/admin/reviews"));
        assertThat(workStatus()).isEqualTo("approved");
    }

    @Test
    void simultaneousDecisionsRecordExactlyOne() throws Exception {
        List<Callable<Outcome>> decisions = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            decisions.add(() -> desk.approve(admin.id(), work, 0, null));
            decisions.add(() -> desk.sendFeedback(admin.id(), work, 0, "Hmm"));
        }
        int done = 0;
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(decisions)) {
                done += result.get() == Outcome.DONE ? 1 : 0;
            }
        }

        assertThat(done).isEqualTo(1);
        assertThat(count(jdbc, "reviews")).isEqualTo(1);
        assertThat(audit()).hasSize(1);
    }

    // The audit log

    @ParameterizedTest
    @ValueSource(strings = {"UPDATE admin_audit SET action = 'x'", "DELETE FROM admin_audit", "TRUNCATE admin_audit"})
    void auditLogIsAppendOnly(String tampering) {
        desk.approve(admin.id(), work, 0, null);

        assertThatThrownBy(() -> jdbc.sql(tampering).update()).hasMessageContaining("append-only");

        assertThat(audit()).hasSize(1);
    }

    @Test
    void ifTheAuditCannotBeWrittenNothingHappens() {
        jdbc.sql("ALTER TABLE admin_audit ADD CONSTRAINT broken CHECK (action <> 'work.approved')").update();
        try {
            assertThatThrownBy(() -> desk.approve(admin.id(), work, 0, null)).hasMessageContaining("broken");
        } finally {
            jdbc.sql("ALTER TABLE admin_audit DROP CONSTRAINT broken").update();
        }

        assertThat(workStatus()).isEqualTo("pending");
        assertThat(count(jdbc, "reviews")).isZero();
    }

    private long addWork(String title, String status) {
        return jdbc.sql("""
                        INSERT INTO works (artist_id, title, length_minutes, context_note, cdn_video_id, status)
                        SELECT id, :title, 12, 'About <water>', gen_random_uuid(), :status FROM artists RETURNING id
                        """)
                .param("title", title).param("status", status).query(Long.class).single();
    }

    private String workStatus() {
        return jdbc.sql("SELECT status FROM works WHERE id = ?").param(work).query(String.class).single();
    }

    private List<String> audit() {
        return jdbc.sql("SELECT action || ' ' || target FROM admin_audit ORDER BY id").query(String.class).list();
    }

    private ResultActions open(String path) throws Exception {
        return mvc.perform(get(path).with(SignedIn.as(admin)));
    }

    private ResultActions decide(Account who, String action, int round, String... field) throws Exception {
        var request = post("/admin/reviews/" + work + "/" + action).param("round", "" + round)
                .with(csrf()).with(SignedIn.as(who));
        if (field.length > 0) {
            request.param(field[0], field[1]);
        }
        return mvc.perform(request);
    }
}
