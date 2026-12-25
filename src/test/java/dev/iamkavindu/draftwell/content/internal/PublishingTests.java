package dev.iamkavindu.draftwell.content.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import dev.iamkavindu.draftwell.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Preview and publishing, through the real security chain and a PostgreSQL container. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PublishingTests {

    record Writer(UUID siteId, RequestPostProcessor signedIn) {}

    record Answer(int status, String redirect, String hxRedirect, String page) {}

    @Autowired
    MockMvc mvc;

    @MockitoSpyBean
    PostRepository posts;

    @Autowired
    EntityManager entityManager;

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

    // --- helpers -------------------------------------------------------------------------------

    private Answer send(Writer who, MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request.with(who.signedIn())).andReturn().getResponse();
        return new Answer(
                response.getStatus(),
                response.getRedirectedUrl(),
                response.getHeader("HX-Redirect"),
                response.getContentAsString());
    }

    private UUID draft(Writer who, String title, String markdown) throws Exception {
        UUID id = UUID.fromString(
                send(who, post("/posts").with(csrf())).redirect().substring("/posts/".length()));
        assertThat(save(who, id, title, markdown).status()).isEqualTo(200);
        return id;
    }

    private Answer save(Writer who, UUID id, String title, String markdown, String... extra) throws Exception {
        var request = post("/posts/{id}", id)
                .with(csrf())
                .header("HX-Request", "true")
                .param("title", title)
                .param("markdown", markdown)
                .param("tags", "java, web")
                .param("version", String.valueOf(version(id)));
        for (int i = 0; i < extra.length; i += 2) {
            request.param(extra[i], extra[i + 1]);
        }
        return send(who, request);
    }

    private Answer publish(Writer who, UUID id, long version, String slug) throws Exception {
        return send(
                who,
                post("/posts/{id}/publish", id)
                        .with(csrf())
                        .param("version", String.valueOf(version))
                        .param("slug", slug));
    }

    private Answer publish(Writer who, UUID id, String slug) throws Exception {
        return publish(who, id, version(id), slug);
    }

    private Answer unpublish(Writer who, UUID id) throws Exception {
        return send(who, post("/posts/{id}/unpublish", id).with(csrf()));
    }

    private long version(UUID id) {
        return jdbc.queryForObject("select version from post where id = ?", Long.class, id);
    }

    private Map<String, Object> row(String table, String key, UUID id) {
        return jdbc.queryForMap("select * from " + table + " where " + key + " = ?", id);
    }

    private Map<String, Object> snapshot(UUID id) {
        return row("published_post", "post_id", id);
    }

    private int snapshots() {
        return jdbc.queryForObject("select count(*) from published_post", Integer.class);
    }

    private String listStatus(Writer who) throws Exception {
        var badge = Pattern.compile("class=\"badge\"[^>]*>([^<]*)<");
        var matcher = badge.matcher(send(who, get("/posts")).page());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1).strip();
    }

    /** The opening tag of the element with this id. */
    private static String tag(String page, String id) {
        var matcher = Pattern.compile("<[a-z]+[^>]*\\sid=\"" + id + "\"[^>]*>").matcher(page);
        assertThat(matcher.find()).as("element #%s", id).isTrue();
        return matcher.group();
    }

    // --- publishing ----------------------------------------------------------------------------

    @Test
    void publishingStoresASnapshot() throws Exception {
        UUID id = draft(ada, "Hello World", "Some *text*.");

        Answer answer = publish(ada, id, "hello-world");

        assertThat(answer.redirect()).isEqualTo("/posts/" + id);
        Map<String, Object> copy = snapshot(id);
        assertThat(copy.get("slug")).isEqualTo("hello-world");
        assertThat(copy.get("title")).isEqualTo("Hello World");
        assertThat(copy.get("html").toString()).contains("<em>text</em>");
        assertThat(copy.get("excerpt")).isEqualTo("Some text.");
        assertThat(copy.get("published_at")).isNotNull().isEqualTo(copy.get("republished_at"));
        assertThat(row("post", "id", id).get("excerpt")).isNull();
        assertThat(listStatus(ada)).isEqualTo("Published");
    }

    @Test
    void aSaveLeavesTheSnapshotAloneAndPublishingAgainUpdatesIt() throws Exception {
        UUID id = draft(ada, "First", "one");
        publish(ada, id, "first");
        Map<String, Object> before = snapshot(id);

        Answer saved = save(ada, id, "Second", "two");

        assertThat(snapshot(id))
                .usingRecursiveComparison()
                .ignoringFields("tags")
                .isEqualTo(before);
        assertThat(saved.page())
                .containsPattern("<hx-partial[^>]*>Published, with changes not yet public</hx-partial>");
        assertThat(listStatus(ada)).isEqualTo("Published, with changes not yet public");

        Answer preview = send(ada, get("/posts/{id}/preview", id));
        assertThat(preview.page())
                .doesNotContain("name=\"slug\"")
                .contains("<code>first</code>")
                .contains("Publish changes");

        publish(ada, id, "a-different-slug");

        Map<String, Object> after = snapshot(id);
        assertThat(after.get("title")).isEqualTo("Second");
        assertThat(after.get("slug")).isEqualTo("first");
        assertThat(after.get("published_at")).isEqualTo(before.get("published_at"));
        assertThat(listStatus(ada)).isEqualTo("Published");
    }

    @Test
    void unpublishingRemovesTheSnapshotAndPublishingAgainKeepsSlugAndDate() throws Exception {
        UUID id = draft(ada, "Title", "body");
        publish(ada, id, "kept");
        Map<String, Object> before = snapshot(id);
        Object editedAt = row("post", "id", id).get("updated_at");

        assertThat(unpublish(ada, id).redirect()).isEqualTo("/posts/" + id);

        assertThat(snapshots()).isZero();
        assertThat(listStatus(ada)).isEqualTo("Unpublished");
        assertThat(row("post", "id", id).get("updated_at")).isEqualTo(editedAt);
        long version = version(id);
        assertThat(unpublish(ada, id).status()).isEqualTo(302); // again: nothing changes
        assertThat(version(id)).isEqualTo(version);

        publish(ada, id, "");

        assertThat(snapshot(id).get("slug")).isEqualTo("kept");
        assertThat(snapshot(id).get("published_at")).isEqualTo(before.get("published_at"));
    }

    @Test
    void deletingAPublishedPostRemovesTheSnapshotAndFreesTheSlug() throws Exception {
        UUID id = draft(ada, "Title", "body");
        publish(ada, id, "gone");
        assertThat(send(ada, get("/posts/{id}", id)).page()).contains("disappears for readers");

        send(ada, post("/posts/{id}/delete", id).with(csrf()));

        assertThat(snapshots()).isZero();
        assertThat(publish(ada, draft(ada, "Other", "body"), "gone").status()).isEqualTo(302);
    }

    // --- refusals ------------------------------------------------------------------------------

    @Test
    void aStaleVersionPublishesNothingAndShowsTheNewPreview() throws Exception {
        UUID id = draft(ada, "Old", "body");
        long previewed = version(id);
        save(ada, id, "New", "body");

        Answer answer = publish(ada, id, previewed, "my-slug");

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.page())
                .containsPattern("<h1 class=\"preview-title\">New</h1>")
                .contains("Nothing was published");
        assertThat(tag(answer.page(), "slug")).contains("value=\"my-slug\"");
        assertThat(snapshots()).isZero();
        assertThat(row("post", "id", id).get("slug")).isNull();
    }

    @ParameterizedTest
    @CsvSource({
        "' ', body, fine, title-error",
        "Title, ' ', fine, body-error",
        "Title, body, Not Valid, slug-error",
        "Title, body, '', slug-error"
    })
    void anInvalidPostPublishesNothing(String title, String body, String slug, String error) throws Exception {
        UUID id = draft(ada, title, body);
        long version = version(id);

        Answer answer = publish(ada, id, slug);

        assertThat(answer.status()).isEqualTo(422);
        tag(answer.page(), error);
        assertThat(snapshots()).isZero();
        assertThat(version(id)).isEqualTo(version);
    }

    @Test
    void aTakenSlugPublishesNothingButAnotherSiteMayUseIt() throws Exception {
        publish(ada, draft(ada, "Same", "body"), "same");
        UUID second = draft(ada, "Same", "body");
        assertThat(tag(send(ada, get("/posts/{id}/preview", second)).page(), "slug"))
                .contains("value=\"same-2\"");

        Answer answer = publish(ada, second, "same");

        assertThat(answer.status()).isEqualTo(422);
        assertThat(answer.page()).contains("already uses");
        assertThat(snapshots()).isEqualTo(1);
        assertThat(publish(grace, draft(grace, "Same", "body"), "same").status())
                .isEqualTo(302);
    }

    @Test
    void aSlugClaimedAtTheSameMomentIsReportedAsTaken() throws Exception {
        publish(ada, draft(ada, "One", "body"), "race");
        UUID second = draft(ada, "Two", "body");
        // As if the other post was not yet committed when the slug was checked.
        doReturn(false).when(posts).existsBySiteIdAndSlug(any(), any());

        Answer answer = publish(ada, second, "race");

        assertThat(answer.status()).isEqualTo(422);
        assertThat(answer.page()).contains("already uses");
        assertThat(snapshots()).isEqualTo(1);
        assertThat(row("post", "id", second).get("status")).isEqualTo("DRAFT");
    }

    // --- requests at the same moment -------------------------------------------------------------

    /**
     * Runs another request in the middle of the next one that writes a post, just before its flush.
     * The other request may have to wait for a row lock, so this gives it a moment and moves on.
     */
    private FutureTask<Answer> duringTheNextWrite(Callable<Answer> other) {
        FutureTask<Answer> task = new FutureTask<>(other);
        AtomicBoolean started = new AtomicBoolean();
        doAnswer(call -> {
                    if (started.compareAndSet(false, true)) {
                        Thread.ofPlatform().start(task).join(Duration.ofSeconds(1));
                    }
                    // The repository is a proxy, so the real method cannot be called from here.
                    // The post is managed, and a flush is all that is left to do.
                    try {
                        entityManager.flush();
                    } catch (OptimisticLockException e) {
                        // The repository would translate it like this.
                        throw EntityManagerFactoryUtils.convertJpaAccessExceptionIfPossible(e);
                    }
                    return call.getArgument(0);
                })
                .when(posts)
                .saveAndFlush(any());
        return task;
    }

    @Test
    void unpublishingWhilePublishingChangesLeavesNoPublicCopy() throws Exception {
        UUID id = draft(ada, "Title", "one");
        publish(ada, id, "race");
        save(ada, id, "Title", "two");
        long previewed = version(id);

        FutureTask<Answer> unpublish = duringTheNextWrite(() -> unpublish(ada, id));
        publish(ada, id, previewed, "");

        assertThat(unpublish.get(10, TimeUnit.SECONDS).status()).isEqualTo(302);
        assertThat(row("post", "id", id).get("status")).isEqualTo("UNPUBLISHED");
        assertThat(snapshots()).isZero();
    }

    @Test
    void aSaveOvertakenByPublishingChangesIsAConflict() throws Exception {
        UUID id = draft(ada, "Title", "one");
        publish(ada, id, "race");
        save(ada, id, "Title", "two");
        long previewed = version(id);

        FutureTask<Answer> publish = duringTheNextWrite(() -> publish(ada, id, previewed, ""));
        Answer save = save(ada, id, "Title", "three");

        assertThat(publish.get(10, TimeUnit.SECONDS).status()).isEqualTo(302);
        assertThat(save.status()).isEqualTo(409);
        assertThat(row("post", "id", id).get("markdown")).isEqualTo("two");
        assertThat(snapshot(id).get("markdown")).isEqualTo("two");
        assertThat(listStatus(ada)).isEqualTo("Published");
    }

    @Test
    void publishingTwiceFromOnePreviewDoesNotClaimThatNothingIsPublic() throws Exception {
        UUID id = draft(ada, "Title", "body");
        long previewed = version(id);
        publish(ada, id, previewed, "twice");

        Answer second = publish(ada, id, previewed, "twice");

        assertThat(second.status()).isEqualTo(409);
        assertThat(second.page()).contains("This post is already public").doesNotContain("Nothing was published");
    }

    // --- preview, access, the editor -----------------------------------------------------------

    @Test
    void thePreviewShowsTheSavedPostAndPublishesNothing() throws Exception {
        UUID id = draft(ada, "<b>Title</b>", "**bold** <script>x</script>");

        String page = send(ada, get("/posts/{id}/preview", id)).page();

        assertThat(page)
                .contains("&lt;b&gt;Title&lt;/b&gt;</h1>")
                .contains("<strong>bold</strong>")
                .contains(">java<", ">web<")
                .doesNotContain("<script>x");
        assertThat(tag(page, "slug")).contains("value=\"b-title-b\"");
        assertThat(snapshots()).isZero();
    }

    @Test
    void anotherWritersPostIs404AndUnchanged() throws Exception {
        UUID id = draft(grace, "Hers", "body");
        publish(grace, id, "hers");
        Map<String, Object> before = row("post", "id", id);

        assertThat(send(ada, get("/posts/{id}/preview", id)).status()).isEqualTo(404);
        assertThat(publish(ada, id, "mine").status()).isEqualTo(404);
        assertThat(unpublish(ada, id).status()).isEqualTo(404);

        assertThat(row("post", "id", id))
                .usingRecursiveComparison()
                .ignoringFields("tags")
                .isEqualTo(before);
        assertThat(snapshots()).isEqualTo(1);
    }

    @Test
    void publishAndUnpublishNeedACsrfToken() throws Exception {
        UUID id = draft(ada, "Title", "body");

        assertThat(send(
                                ada,
                                post("/posts/{id}/publish", id)
                                        .param("version", "1")
                                        .param("slug", "a"))
                        .status())
                .isEqualTo(403);
        assertThat(snapshots()).isZero();
        publish(ada, id, "a");
        assertThat(send(ada, post("/posts/{id}/unpublish", id)).status()).isEqualTo(403);
        assertThat(snapshots()).isEqualTo(1);
    }

    @Test
    void aPreviewSaveRedirectsOnlyWhenItSucceeded() throws Exception {
        UUID id = draft(ada, "Title", "body");

        assertThat(save(ada, id, "Title", "body", "then", "preview").hxRedirect())
                .isEqualTo("/posts/" + id + "/preview");
        assertThat(save(ada, id, "Title", "changed").hxRedirect()).isNull();
        Answer tooLong = save(ada, id, "x".repeat(201), "body", "then", "preview");
        assertThat(tooLong.status()).isEqualTo(422);
        assertThat(tooLong.hxRedirect()).isNull();
    }

    @Test
    void theEditorOffersUnpublishOnlyForAPublishedPost() throws Exception {
        UUID id = draft(ada, "Title", "body");
        String editor = send(ada, get("/posts/{id}", id)).page();
        assertThat(editor)
                .doesNotContain("id=\"unpublish-post\"")
                .contains("<span id=\"post-status\">Draft</span>")
                .containsPattern("<button[^>]*type=\"submit\"[^>]*name=\"then\"[^>]*value=\"preview\"");

        publish(ada, id, "a");

        assertThat(send(ada, get("/posts/{id}", id)).page())
                .contains("id=\"unpublish-post\"")
                .contains("<span id=\"post-status\">Published</span>");
    }
}
