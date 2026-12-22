package com.renaissancestreet.studio;

import static com.renaissancestreet.support.Database.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.renaissancestreet.account.Account;
import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.studio.Work.Status;
import com.renaissancestreet.support.Database;
import com.renaissancestreet.support.SignedIn;
import com.renaissancestreet.video.VideoStorage;
import com.renaissancestreet.web.Pages;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StudioTest {

    static final byte[] MP4 = "\0\0\0\u0018ftypmp42....".getBytes(StandardCharsets.ISO_8859_1);

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired AccountRepository accounts;
    @Autowired GalleryRepository galleries;
    @Autowired WorkRepository works;
    @MockitoSpyBean VideoStorage videos;

    Account asha;
    Account ravi;

    @BeforeEach
    void twoArtists() {
        Database.clear(jdbc);
        asha = artist("asha");
        ravi = artist("ravi");
    }

    // Galleries

    @Test
    void artistCreatesThenEditsTheirGallery() throws Exception {
        saveGallery(asha, asha, "username", " Asha-Paints ", "youtubeHandle", "@AshaPaints",
                "bio", "Ink and river water.", "upiId", "asha@okbank").andExpect(redirectedUrl("/studio"));

        assertThat(gallery(asha)).usingRecursiveComparison().ignoringFields("id", "userId").isEqualTo(new Gallery(
                0, 0, "A Gallery", "asha-paints", "AshaPaints", "Ink and river water.", "asha@okbank"));

        saveGallery(asha, asha, "username", "asha", "bio", " ").andExpect(redirectedUrl("/studio"));

        assertThat(gallery(asha).username()).isEqualTo("asha");
        assertThat(gallery(asha).bio()).isNull();
    }

    @Test
    void nobodyCanSeeOrEditAnotherArtistsGallery() throws Exception {
        saveGallery(asha, asha, "username", "asha");

        saveGallery(ravi, asha, "username", "stolen").andExpect(status().isForbidden());
        perform(ravi, get("/studio/galleries/" + gallery(asha).id())).andExpect(status().isForbidden());
        // Also when their form has mistakes: no peeking through the error page.
        saveGallery(ravi, asha, "username", "!").andExpect(status().isForbidden());

        assertThat(gallery(asha).username()).isEqualTo("asha");
    }

    @Test
    void visitorCannotCreateAGallery() throws Exception {
        Account visitor = accounts.signIn("visitor", "v@example.com", "V");

        saveGallery(visitor, asha, "username", "mine").andExpect(redirectedUrl("/home"));

        assertThat(gallery(asha).isSetUp()).isFalse();
    }

    @Test
    void usernameIsUniqueWhateverItsCase() throws Exception {
        saveGallery(asha, asha, "username", "asha");

        saveGallery(ravi, ravi, "username", "ASHA")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("That username is taken.")));

        assertThat(gallery(ravi).isSetUp()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "username, ab", "username, a b c", "username, asha/paints", "username, -asha", "username, a--b",
            "username, आशा", "username, ''", "galleryName, ''",
            "youtubeHandle, https://youtube.com/@asha",
            "upiId, asha", "upiId, 123456789012", "upiId, 123456789012@SBIN0001234.ifsc.npci"})
    void badGalleryDetailsAreRefused(String field, String value) throws Exception {
        saveGallery(asha, asha, "username", "asha", field, value)
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"problem\">")));

        assertThat(gallery(asha).isSetUp()).isFalse();
    }

    // Adding works

    @Test
    void addingAWorkStoresTheVideoAndKeepsItsIdOnADraft() throws Exception {
        setUp(asha);
        doReturn("cdn-123").when(videos).store(eq("River"), any(), eq((long) MP4.length));

        addWork(asha, MP4, "River", "12", "About a river.").andExpect(redirectedUrlPattern("/studio/works/*"));

        assertThat(jdbc.sql("SELECT cdn_video_id FROM works").query(String.class).single()).isEqualTo("cdn-123");
        assertThat(onlyWork()).usingRecursiveComparison().ignoringFields("id").isEqualTo(
                new Work(0, gallery(asha).id(), "River", 12, "About a river.", Status.DRAFT, null));
    }

    @ParameterizedTest
    @CsvSource({"'', 12, About", "River, '', About", "River, 0, About", "River, abc, About",
            "River, 12, ''", "River, 12, '   '"})
    void titleLengthAndContextAreRequired(String title, String length, String context) throws Exception {
        setUp(asha);

        addWork(asha, MP4, title, length, context)
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"problem\">")));

        assertNothingStored();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<html>not a video</html>", "\0\0\0\u0018ftypheic...."})
    void onlyVideosAreAccepted(String file) throws Exception {
        setUp(asha);

        addWork(asha, file.getBytes(StandardCharsets.ISO_8859_1), "River", "12", "About")
                .andExpect(status().isOk());

        assertNothingStored();
    }

    @Test
    void failedUploadSavesNothingAndSaysSo() throws Exception {
        setUp(asha);
        doThrow(new IOException("down")).when(videos).store(any(), any(), anyLong());

        addWork(asha, MP4, "River", "12", "About")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nothing was saved")));

        assertThat(count(jdbc, "works")).isZero();
    }

    @Test
    void worksNeedAGalleryFirst() throws Exception {
        addWork(asha, MP4, "River", "12", "About").andExpect(redirectedUrl("/studio"));
        perform(asha, get("/studio/works/new")).andExpect(redirectedUrl("/studio"));

        assertNothingStored();
    }

    @Test
    void uploadsAreLimitedPerDay() throws Exception {
        setUp(asha);
        drafts(asha, StudioController.UPLOADS_PER_DAY);

        addWork(asha, MP4, "One more", "12", "About")
                .andExpect(content().string(containsString("Please come back tomorrow.")));
        assertThat(count(jdbc, "works")).isEqualTo(StudioController.UPLOADS_PER_DAY);

        jdbc.sql("UPDATE works SET created_at = now() - INTERVAL '25 hours'").update();
        addWork(asha, MP4, "One more", "12", "About").andExpect(redirectedUrlPattern("/studio/works/*"));
    }

    // Submitting

    @Test
    void savingADraftDoesNotSubmitIt() throws Exception {
        long id = draft(asha);

        saveWork(asha, id, "", "New title").andExpect(redirectedUrl("/studio/works/" + id));

        assertThat(onlyWork().title()).isEqualTo("New title");
        assertThat(onlyWork().status()).isEqualTo(Status.DRAFT);
    }

    @Test
    void submittingSavesTheFormAndSetsPending() throws Exception {
        long id = draft(asha);

        saveWork(asha, id, "/submit", "Final title").andExpect(redirectedUrl("/studio/works/" + id));

        assertThat(onlyWork().title()).isEqualTo("Final title");
        assertThat(jdbc.sql("SELECT status FROM works").query(String.class).single()).isEqualTo("pending");
        perform(asha, get("/studio")).andExpect(content().string(containsString("In review")));
    }

    @Test
    void submittingWithoutContextIsRefused() throws Exception {
        long id = draft(asha);

        perform(asha, post("/studio/works/" + id + "/submit").with(csrf())
                .param("title", "River").param("lengthMinutes", "12").param("contextNote", " "))
                .andExpect(status().isOk());

        assertThat(onlyWork().status()).isEqualTo(Status.DRAFT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "approved"})
    void aWorkInReviewOrApprovedCannotBeChanged(String status) throws Exception {
        long id = draft(asha);
        jdbc.sql("UPDATE works SET status = ?, policy_version = 'draft-1', approved_at = now()").param(status).update();

        saveWork(asha, id, "", "Swapped");
        saveWork(asha, id, "/submit", "Swapped");

        assertThat(onlyWork().title()).isEqualTo("River");
        assertThat(onlyWork().status().name()).isEqualToIgnoringCase(status);
        perform(asha, get("/studio/works/" + id))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("<textarea"))));
    }

    @Test
    void feedbackIsShownAndTheWorkCanBeChangedAndResubmitted() throws Exception {
        long id = draft(asha);
        jdbc.sql("UPDATE works SET status = 'feedback', reviewer_note = 'Say <more>'").update();

        perform(asha, get("/studio/works/" + id))
                .andExpect(content().string(containsString("Say &lt;more&gt;")))
                .andExpect(content().string(containsString("<textarea")));

        saveWork(asha, id, "", "Better");
        assertThat(onlyWork().status()).isEqualTo(Status.FEEDBACK);

        saveWork(asha, id, "/submit", "Best");
        assertThat(onlyWork().status()).isEqualTo(Status.PENDING);
        assertThat(onlyWork().title()).isEqualTo("Best");
    }

    @Test
    void changingTheYouTubeHandleMeansItMustBeCheckedAgain() throws Exception {
        saveGallery(asha, asha, "username", "asha", "youtubeHandle", "AshaPaints");
        jdbc.sql("UPDATE artists SET youtube_handle_checked_at = now() WHERE youtube_handle IS NOT NULL").update();

        saveGallery(asha, asha, "username", "asha", "youtubeHandle", "@AshaPaints", "bio", "New bio");
        assertThat(count(jdbc, "artists WHERE youtube_handle_checked_at IS NOT NULL")).isEqualTo(1);

        saveGallery(asha, asha, "username", "asha", "youtubeHandle", "SomeoneFamous");
        assertThat(count(jdbc, "artists WHERE youtube_handle_checked_at IS NOT NULL")).isZero();
    }

    @Test
    void nobodyCanSeeChangeOrSubmitAnotherArtistsWork() throws Exception {
        long id = draft(asha);

        perform(ravi, get("/studio/works/" + id)).andExpect(status().isForbidden());
        saveWork(ravi, id, "", "Stolen").andExpect(status().isForbidden());
        saveWork(ravi, id, "/submit", "Stolen").andExpect(status().isForbidden());
        perform(ravi, get("/studio/works/999999")).andExpect(status().isForbidden());

        assertThat(onlyWork().title()).isEqualTo("River");
        assertThat(onlyWork().status()).isEqualTo(Status.DRAFT);
    }

    // The Studio page

    @Test
    void studioListsOnlyOnesOwnWorksOnNumberedPages() throws Exception {
        setUp(ravi);
        works.addDraft(gallery(ravi).id(), new WorkForm("Ravi’s work", 5, "About"), "ravi-video");
        setUp(asha);
        drafts(asha, Pages.SIZE + 1);

        String first = perform(asha, get("/studio")).andReturn().getResponse().getContentAsString();
        String second = perform(asha, get("/studio?page=2")).andReturn().getResponse().getContentAsString();

        assertThat(first).contains("Work 25<", "Work 2<", "href=\"/studio?page=2\"")
                .doesNotContain("Work 1<", "Ravi’s work");
        assertThat(second).contains("Work 1<").doesNotContain("Work 2<");
        for (String page : new String[] {"0", "3"}) {
            perform(asha, get("/studio?page=" + page)).andExpect(status().isNotFound());
        }
    }

    @Test
    void whatArtistsWriteIsEscapedAndTheCdnIdIsNotShown() throws Exception {
        setUp(asha);
        long id = works.addDraft(gallery(asha).id(), new WorkForm("<script>x</script>", 5, "</textarea><b>"), "cdn-1");

        for (String path : new String[] {"/studio", "/studio/works/" + id}) {
            perform(asha, get(path)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("<script>x"))))
                    .andExpect(content().string(not(containsString("</textarea><b>"))))
                    .andExpect(content().string(not(containsString("cdn-1"))));
        }
    }

    private Account artist(String name) {
        Account account = accounts.signIn(name, name + "@example.com", name);
        accounts.becomeArtist(account.id());
        return account;
    }

    private Gallery gallery(Account account) {
        return galleries.ofUser(account.id());
    }

    private void setUp(Account account) {
        galleries.save(gallery(account).id(),
                new GalleryForm("A Gallery", account.displayName(), null, null, null));
    }

    private long draft(Account account) {
        setUp(account);
        return works.addDraft(gallery(account).id(), new WorkForm("River", 12, "About"), "video");
    }

    private void drafts(Account account, int count) {
        for (int n = 1; n <= count; n++) {
            works.addDraft(gallery(account).id(), new WorkForm("Work " + n, 1, "About"), "video-" + n);
        }
    }

    private Work onlyWork() {
        return works.find(jdbc.sql("SELECT id FROM works").query(Long.class).single()).orElseThrow();
    }

    private void assertNothingStored() throws IOException {
        verify(videos, never()).store(any(), any(), anyLong());
        assertThat(count(jdbc, "works")).isZero();
    }

    private ResultActions perform(Account who, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(SignedIn.as(who)));
    }

    /** Fields are name, value pairs; later ones win. */
    private ResultActions saveGallery(Account who, Account whose, String... fields) throws Exception {
        var values = new LinkedHashMap<String, String>();
        values.put("galleryName", "A Gallery");
        for (int i = 0; i < fields.length; i += 2) {
            values.put(fields[i], fields[i + 1]);
        }
        var request = post("/studio/galleries/" + gallery(whose).id()).with(csrf());
        values.forEach(request::param);
        return perform(who, request);
    }

    private ResultActions addWork(Account who, byte[] file, String title, String length, String context)
            throws Exception {
        return mvc.perform(multipart("/studio/works").file(new MockMultipartFile("video", "v.mp4", "video/mp4", file))
                .param("title", title).param("lengthMinutes", length).param("contextNote", context)
                .with(csrf()).with(SignedIn.as(who)));
    }

    private ResultActions saveWork(Account who, long id, String action, String title) throws Exception {
        return perform(who, post("/studio/works/" + id + action).with(csrf())
                .param("title", title).param("lengthMinutes", "12").param("contextNote", "About"));
    }
}
