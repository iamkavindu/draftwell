package dev.iamkavindu.draftwell.content.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.iamkavindu.draftwell.TestcontainersConfiguration;
import jakarta.servlet.RequestDispatcher;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Drafts and the editor, through the real security chain and a PostgreSQL container. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PostTests {

    /** A signed-in writer: their site, and a request post-processor that signs requests in. */
    record Writer(UUID siteId, RequestPostProcessor signedIn) {}

    @Autowired
    MockMvc mvc;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ClientRegistrationRepository registrations;

    Writer ada;
    Writer grace;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from post");
        jdbc.update("delete from site");
        jdbc.update("delete from app_user");
        ada = writer("1001");
        grace = writer("1002");
    }

    // --- helpers -------------------------------------------------------------------------------

    private Writer writer(String subject) {
        UUID userId = UUID.randomUUID();
        UUID siteId = UUID.randomUUID();
        jdbc.update(
                "insert into app_user (id, provider, subject, email) values (?, 'github', ?, null)", userId, subject);
        jdbc.update("insert into site (id, owner_id, site_key) values (?, ?, ?)", siteId, userId, "key-" + subject);
        RequestPostProcessor signedIn = oauth2Login()
                .clientRegistration(registrations.findByRegistrationId("github"))
                .oauth2User(new DefaultOAuth2User(
                        AuthorityUtils.createAuthorityList("ROLE_USER"), Map.of("id", subject), "id"));
        return new Writer(siteId, signedIn);
    }

    private Post draftOf(Writer owner) {
        return posts.saveAndFlush(Post.draft(owner.siteId(), Instant.now().truncatedTo(ChronoUnit.MICROS)));
    }

    private Post reload(Post post) {
        return posts.findById(post.getId()).orElseThrow();
    }

    private MockHttpServletRequestBuilder save(
            Writer who, Post post, long version, String title, String markdown, String tags, String excerpt) {
        return post("/posts/{id}", post.getId())
                .with(who.signedIn())
                .with(csrf())
                .header("HX-Request", "true")
                .param("title", title)
                .param("markdown", markdown)
                .param("tags", tags)
                .param("excerpt", excerpt)
                .param("version", String.valueOf(version));
    }

    private MockHttpServletRequestBuilder saveUnchanged(Writer who, Post post) {
        return save(
                who,
                post,
                post.getVersion(),
                post.getTitle(),
                post.getMarkdown(),
                String.join(", ", post.getTags()),
                post.getExcerpt());
    }

    // --- creating ------------------------------------------------------------------------------

    @Test
    void creatingAPostGivesAnEmptyDraftOwnedByTheWritersSite() throws Exception {
        MvcResult result = mvc.perform(post("/posts").with(ada.signedIn()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(posts.count()).isEqualTo(1);
        Post created = posts.findAll().getFirst();
        assertThat(created.getSiteId()).isEqualTo(ada.siteId());
        assertThat(created.getTitle()).isEmpty();
        assertThat(created.getMarkdown()).isEmpty();
        assertThat(created.getExcerpt()).isEmpty();
        assertThat(created.getTags()).isEmpty();
        assertThat(created.getStatus()).isEqualTo("DRAFT");
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/posts/" + created.getId());
    }

    // --- saving --------------------------------------------------------------------------------

    @Test
    void saveStoresAllFourFieldsRaisesTheVersionAndNormalisesTagsAndLineEndings() throws Exception {
        Post post = draftOf(ada);

        mvc.perform(save(ada, post, 0, "My title", "one\r\ntwo\rthree", " Java, spring ,JAVA,,Boot ", "As typed  "))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"version\" value=\"1\"")))
                .andExpect(content().string(containsString("Saved at")));

        Post saved = reload(post);
        assertThat(saved.getTitle()).isEqualTo("My title");
        assertThat(saved.getMarkdown()).isEqualTo("one\ntwo\nthree");
        assertThat(saved.getTags()).containsExactly("java", "spring", "boot");
        assertThat(saved.getExcerpt()).isEqualTo("As typed  ");
        assertThat(saved.getVersion()).isEqualTo(1);
        assertThat(saved.getUpdatedAt()).isAfter(post.getUpdatedAt());
    }

    @Test
    void saveWithNoChangesLeavesVersionAndEditTimeAlone() throws Exception {
        Post post = draftOf(ada);
        mvc.perform(save(ada, post, 0, "T", "line\r\nline", "a, b", "e")).andExpect(status().isOk());
        Post before = reload(post);

        // The browser sends the same text again, with the version the last answer gave.
        mvc.perform(save(ada, before, before.getVersion(), "T", "line\r\nline", "A,B", "e"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"" + before.getVersion() + "\"")));

        Post after = reload(post);
        assertThat(after.getVersion()).isEqualTo(before.getVersion());
        assertThat(after.getUpdatedAt()).isEqualTo(before.getUpdatedAt());
    }

    @Test
    void staleVersionGives409AndChangesNothing() throws Exception {
        Post post = draftOf(ada);
        mvc.perform(save(ada, post, 0, "First", "", "", "")).andExpect(status().isOk());
        Post before = reload(post);

        mvc.perform(save(ada, post, 0, "Second", "other text", "x", "y"))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("edited elsewhere")))
                .andExpect(content().string(containsString("target=\"_blank\"")));

        Post after = reload(post);
        assertThat(after.getTitle()).isEqualTo("First");
        assertThat(after.getMarkdown()).isEmpty();
        assertThat(after.getVersion()).isEqualTo(before.getVersion());
        assertThat(after.getUpdatedAt()).isEqualTo(before.getUpdatedAt());
    }

    static List<Arguments> overTheLimit() {
        return List.of(
                Arguments.of("title", "x".repeat(201), "Title"),
                Arguments.of("markdown", "x".repeat(100_001), "Body"),
                Arguments.of("excerpt", "x".repeat(301), "Excerpt"),
                Arguments.of("tags", "a,b,c,d,e,f,g,h,i,j,k", "Tags"),
                Arguments.of("tags", "ok, " + "t".repeat(51), "Tags"));
    }

    @ParameterizedTest
    @MethodSource("overTheLimit")
    void eachLimitGives422NamesTheFieldAndChangesNothing(String field, String value, String named) throws Exception {
        Post post = draftOf(ada);
        Map<String, String> form =
                new java.util.HashMap<>(Map.of("title", "", "markdown", "", "tags", "", "excerpt", ""));
        form.put(field, value);

        mvc.perform(save(ada, post, 0, form.get("title"), form.get("markdown"), form.get("tags"), form.get("excerpt")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().string(containsString("Not saved: " + named)))
                .andExpect(content().string(containsString("name=\"version\" value=\"0\"")));

        Post after = reload(post);
        assertThat(after.getVersion()).isEqualTo(0);
        assertThat(after.getUpdatedAt()).isEqualTo(post.getUpdatedAt());
        assertThat(after.getTitle()).isEmpty();
        assertThat(after.getMarkdown()).isEmpty();
        assertThat(after.getTags()).isEmpty();
        assertThat(after.getExcerpt()).isEmpty();
    }

    @Test
    void valuesExactlyAtTheLimitAreSaved() throws Exception {
        Post post = draftOf(ada);
        String tags = "a,b,c,d,e,f,g,h,i," + "t".repeat(50);

        mvc.perform(save(ada, post, 0, "x".repeat(200), "x".repeat(100_000), tags, "x".repeat(300)))
                .andExpect(status().isOk());

        assertThat(reload(post).getVersion()).isEqualTo(1);
    }

    @Test
    void aTitleIsOneLine() throws Exception {
        Post post = draftOf(ada);

        mvc.perform(save(ada, post, 0, "one\ntwo", "", "", "")).andExpect(status().isOk());

        assertThat(reload(post).getTitle()).isEqualTo("one two");
    }

    // --- other writers -------------------------------------------------------------------------

    @Test
    void anotherWritersPostIs404ForReadingSavingAndDeletingAndIsNotListed() throws Exception {
        Post theirs = draftOf(grace);
        theirs.setTitle("Grace's secret title");
        theirs = posts.saveAndFlush(theirs);
        Post missing = Post.draft(ada.siteId(), Instant.now()); // never stored

        mvc.perform(get("/posts/{id}", theirs.getId()).with(ada.signedIn())).andExpect(status().isNotFound());
        mvc.perform(saveUnchanged(ada, theirs)).andExpect(status().isNotFound());
        mvc.perform(post("/posts/{id}/delete", theirs.getId())
                        .with(ada.signedIn())
                        .with(csrf()))
                .andExpect(status().isNotFound());

        // The same answer as for a post that does not exist.
        MvcResult theirsResult = mvc.perform(get("/posts/{id}", theirs.getId()).with(ada.signedIn()))
                .andReturn();
        MvcResult missingResult = mvc.perform(
                        get("/posts/{id}", missing.getId()).with(ada.signedIn()))
                .andReturn();
        assertThat(theirsResult.getResponse().getStatus())
                .isEqualTo(missingResult.getResponse().getStatus());

        mvc.perform(get("/posts").with(ada.signedIn()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Grace's secret title"))));

        Post after = reload(theirs);
        assertThat(after.getTitle()).isEqualTo("Grace's secret title");
        assertThat(after.getVersion()).isEqualTo(theirs.getVersion());
    }

    /** MockMvc does not forward to /error as a server does, so the test asks for it directly. */
    @Test
    void aMissingPageShowsTheAppsOwnErrorPageAlsoSignedOut() throws Exception {
        mvc.perform(get("/error")
                        .accept("text/html")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("secret detail")))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Page not found")))
                .andExpect(content().string(containsString("href=\"/posts\"")))
                .andExpect(content().string(not(containsString("secret detail"))));
        // A mistyped post address.
        mvc.perform(get("/error").accept("text/html").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 400))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("This page does not exist")));
        mvc.perform(get("/error").accept("text/html").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(containsString("Something went wrong")));
    }

    // --- deleting ------------------------------------------------------------------------------

    @Test
    void deleteRemovesThePostAlsoWhenItsVersionMovedOnAndAfterwardsItIs404() throws Exception {
        Post post = draftOf(ada);
        mvc.perform(save(ada, post, 0, "Doomed", "", "", "")).andExpect(status().isOk());
        assertThat(reload(post).getVersion()).isEqualTo(1); // the page may still hold version 0

        mvc.perform(post("/posts/{id}/delete", post.getId())
                        .with(ada.signedIn())
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/posts"));

        assertThat(posts.findById(post.getId())).isEmpty();
        mvc.perform(post("/posts/{id}/delete", post.getId())
                        .with(ada.signedIn())
                        .with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(save(ada, post, 1, "Again", "", "", "")).andExpect(status().isNotFound());
        mvc.perform(get("/posts/{id}", post.getId()).with(ada.signedIn())).andExpect(status().isNotFound());
    }

    @Test
    void deleteConfirmationShowsAfterTheRedirect() throws Exception {
        Post post = draftOf(ada);

        mvc.perform(post("/posts/{id}/delete", post.getId())
                        .with(ada.signedIn())
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("toasts"));
        mvc.perform(get("/posts")
                        .with(ada.signedIn())
                        .flashAttr(
                                "toasts", List.of(io.github.wimdeblauwe.shadleaf.toast.Toast.success("Post deleted"))))
                .andExpect(content().string(containsString("Post deleted")));
    }

    // --- CSRF and signed-out requests ----------------------------------------------------------

    @Test
    void saveAndDeleteWithoutACsrfTokenAreRefused() throws Exception {
        Post post = draftOf(ada);

        mvc.perform(post("/posts/{id}", post.getId())
                        .with(ada.signedIn())
                        .header("HX-Request", "true")
                        .param("title", "Hacked")
                        .param("version", "0"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/posts/{id}/delete", post.getId()).with(ada.signedIn()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/posts").with(ada.signedIn())).andExpect(status().isForbidden());

        assertThat(reload(post).getTitle()).isEmpty();
    }

    @Test
    void aSignedOutHtmxSaveGives401() throws Exception {
        Post post = draftOf(ada);

        mvc.perform(post("/posts/{id}", post.getId())
                        .with(csrf())
                        .header("HX-Request", "true")
                        .param("title", "x")
                        .param("version", "0"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * What a browser really sends after its session is gone: no session, so no valid CSRF token
     * either. Without the csrf() helper the CSRF check refuses the request first.
     */
    @Test
    void aSignedOutHtmxSaveWithoutAValidCsrfTokenAlsoGives401() throws Exception {
        Post post = draftOf(ada);

        mvc.perform(post("/posts/{id}", post.getId())
                        .header("HX-Request", "true")
                        .param("title", "x")
                        .param("version", "0"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/posts/{id}", post.getId())
                        .header("HX-Request", "true")
                        .param("_csrf", "stale-token")
                        .param("version", "0"))
                .andExpect(status().isUnauthorized());
        // A plain signed-out form post is sent to sign-in, as any signed-out page request is.
        mvc.perform(post("/posts/{id}", post.getId()).param("version", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login")));

        assertThat(reload(post).getTitle()).isEmpty();
    }

    @Test
    void signedOutPageRequestsStillRedirectToSignIn() throws Exception {
        Post post = draftOf(ada);

        // Without an Accept header, and with a browser's.
        mvc.perform(get("/posts"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login")));
        mvc.perform(get("/posts/{id}", post.getId()).accept("text/html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login")));
        mvc.perform(post("/posts/{id}", post.getId()).with(csrf()).param("version", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login")));
    }

    // --- rendering -----------------------------------------------------------------------------

    @Test
    void aBodyThatTriesToCloseTheTextareaComesBackEscaped() throws Exception {
        Post post = draftOf(ada);
        String attack = "</textarea><script>alert(1)</script>";
        mvc.perform(save(ada, post, 0, "</textarea><script>alert(2)</script>", attack, "<b>x</b>", attack))
                .andExpect(status().isOk());

        mvc.perform(get("/posts/{id}", post.getId()).with(ada.signedIn()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert"))))
                .andExpect(content().string(not(containsString("</textarea><script>"))));
        mvc.perform(get("/posts").with(ada.signedIn()))
                .andExpect(content().string(not(containsString("<script>alert"))));
    }

    @Test
    void theDeleteQuestionCutsAVeryLongTitleButTheTitleFieldKeepsAllOfIt() throws Exception {
        Post post = draftOf(ada);
        String url = "https://example.com/" + "a".repeat(180);
        mvc.perform(save(ada, post, 0, url, "", "", "")).andExpect(status().isOk());

        String html = mvc.perform(get("/posts/{id}", post.getId()).with(ada.signedIn()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(html).contains("Delete “" + url.substring(0, 80) + "…”?").contains(url + "</textarea>");
    }

    @Test
    void theDeleteQuestionNeverCutsAnEmojiInHalf() throws Exception {
        Post post = draftOf(ada);
        String start = "a".repeat(79) + "😀";
        mvc.perform(save(ada, post, 0, start + " more", "", "", "")).andExpect(status().isOk());

        mvc.perform(get("/posts/{id}", post.getId()).with(ada.signedIn()))
                .andExpect(content().string(containsString("Delete “" + start + "…”?")));
    }

    @Test
    void theEditorShowsTheSavedTextAndTheVersion() throws Exception {
        Post post = draftOf(ada);
        mvc.perform(save(ada, post, 0, "Hello", "Body & more", "a, b", "Short")).andExpect(status().isOk());

        mvc.perform(get("/posts/{id}", post.getId()).with(ada.signedIn()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hello")))
                .andExpect(content().string(containsString("Body &amp; more")))
                .andExpect(content().string(containsString("value=\"a, b\"")))
                .andExpect(content().string(containsString("name=\"version\" value=\"1\"")))
                .andExpect(content().string(containsString("Delete post")));
    }

    /** With restored text and a fresh version, a save would overwrite newer text without a conflict. */
    @Test
    void theBrowserMayNotRestoreOldTextIntoTheEditor() throws Exception {
        mvc.perform(get("/posts/{id}", draftOf(ada).getId()).with(ada.signedIn()))
                .andExpect(
                        content().string(matchesPattern("(?s).*<form id=\"post-form\"[^>]* autocomplete=\"off\".*")));
    }

    @Test
    void aBodyThatStartsWithBlankLinesSurvivesAReloadAndSave() throws Exception {
        Post post = draftOf(ada);
        mvc.perform(save(ada, post, 0, "T", "\n\nstart", "", "")).andExpect(status().isOk());

        // A browser drops one line break right after <textarea>, so the page must send one extra.
        String html = mvc.perform(get("/posts/{id}", post.getId()).with(ada.signedIn()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        int open = html.indexOf("<textarea", html.indexOf("name=\"markdown\"") - 200);
        String afterTag = html.substring(html.indexOf('>', open) + 1);
        assertThat(afterTag).startsWith("\n\n\nstart");
    }

    // --- the list ------------------------------------------------------------------------------

    @Test
    void theListIsOrderedPagedAndShowsUntitledPosts() throws Exception {
        Instant base = Instant.parse("2026-01-01T00:00:00Z");
        for (int i = 0; i < 25; i++) {
            Post post = Post.draft(ada.siteId(), base.plusSeconds(i * 60L));
            if (i != 0) {
                post.setTitle("Post %02d".formatted(i));
            }
            posts.save(post);
        }
        draftOf(grace);

        String first = mvc.perform(get("/posts").with(ada.signedIn()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(first.indexOf("Post 24")).isGreaterThan(-1).isLessThan(first.indexOf("Post 23"));
        assertThat(first).contains("Post 05").doesNotContain("Post 04").doesNotContain("Untitled");
        assertThat(first).contains("Draft");

        String second = mvc.perform(get("/posts").param("page", "1").with(ada.signedIn()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(second).contains("Post 04").contains("Post 01").contains("Untitled");
        assertThat(second).doesNotContain("Post 05");
    }

    @Test
    void aPagePastTheEndRedirectsToTheLastPage() throws Exception {
        mvc.perform(get("/posts").param("page", "9").with(ada.signedIn())).andExpect(redirectedUrl("/posts?page=0"));

        for (int i = 0; i < 21; i++) {
            draftOf(ada);
        }
        for (String page : List.of("9", "2147483647")) {
            mvc.perform(get("/posts").param("page", page).with(ada.signedIn()))
                    .andExpect(redirectedUrl("/posts?page=1"));
        }
    }

    @Test
    void theListHandlesHavingNoPosts() throws Exception {
        draftOf(grace);

        mvc.perform(get("/posts").with(ada.signedIn()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No posts yet")))
                .andExpect(content().string(containsString("New post")));
    }

    @Test
    void theListHasNoDeleteButton() throws Exception {
        draftOf(ada);

        mvc.perform(get("/posts").with(ada.signedIn())).andExpect(content().string(not(containsString("Delete"))));
    }

    @Test
    void homePageLinksToTheList() throws Exception {
        mvc.perform(get("/").with(ada.signedIn()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/posts\"")));
    }
}
