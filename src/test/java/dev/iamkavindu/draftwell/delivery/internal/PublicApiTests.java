package dev.iamkavindu.draftwell.delivery.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import dev.iamkavindu.draftwell.TestcontainersConfiguration;
import dev.iamkavindu.draftwell.content.internal.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.yaml.snakeyaml.Yaml;

/** The public API as an anonymous caller sees it. Posts are made through the writer's own forms. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PublicApiTests {

    private static final String ADA = "/api/v1/sites/key-1001/posts";
    private static final String GRACE = "/api/v1/sites/key-1002/posts";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ClientRegistrationRepository registrations;

    Writer ada;
    Writer grace;

    @BeforeEach
    void setUp() {
        Writer.deleteAll(jdbc);
        ada = Writer.create(jdbc, registrations, "1001");
        grace = Writer.create(jdbc, registrations, "1002");
    }

    // --- helpers -------------------------------------------------------------------------------

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }

    private MockHttpServletResponse call(String path) throws Exception {
        return send(get(path));
    }

    /** JSON is also YAML, so one parser reads the answers and the contract. */
    private static Map<String, Object> json(MockHttpServletResponse response) throws Exception {
        return new Yaml().load(response.getContentAsString());
    }

    private static List<Object> slugs(MockHttpServletResponse list) throws Exception {
        return maps(json(list).get("content")).stream()
                .map(post -> post.get("slug"))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> maps(Object value) {
        return value == null ? List.of() : (List<Map<String, Object>>) value;
    }

    private UUID draft(Writer who, String title, String markdown) throws Exception {
        String location = send(post("/posts").with(who.signedIn()).with(csrf())).getRedirectedUrl();
        UUID id = UUID.fromString(location.substring("/posts/".length()));
        save(who, id, title, markdown);
        return id;
    }

    private void save(Writer who, UUID id, String title, String markdown) throws Exception {
        assertThat(form(who, "/posts/" + id, id, "title", title, "markdown", markdown, "tags", "java, web"))
                .isEqualTo(200);
    }

    private void publish(Writer who, UUID id, String slug) throws Exception {
        assertThat(form(who, "/posts/" + id + "/publish", id, "slug", slug)).isEqualTo(302);
    }

    private int form(Writer who, String path, UUID id, String... fields) throws Exception {
        var request = post(path).with(who.signedIn()).with(csrf());
        request.param("version", jdbc.queryForObject("select version from post where id = ?", String.class, id));
        for (int i = 0; i < fields.length; i += 2) {
            request.param(fields[i], fields[i + 1]);
        }
        return send(request).getStatus();
    }

    // --- the list ------------------------------------------------------------------------------

    @Test
    void theListHasTheMetadataOfPublishedPostsAndNoContent() throws Exception {
        publish(ada, draft(ada, "Hello <World>", "Some *text*."), "hello");
        draft(ada, "Only a draft", "body");

        MockHttpServletResponse response = call(ADA);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("public, no-cache");
        assertThat(json(response).get("page"))
                .isEqualTo(Map.of("size", 20, "number", 0, "totalElements", 1, "totalPages", 1));
        Map<String, Object> post = maps(json(response).get("content")).getFirst();
        assertThat(post)
                .containsOnlyKeys("slug", "title", "excerpt", "tags", "publishedAt", "updatedAt")
                .containsEntry("slug", "hello")
                .containsEntry("title", "Hello <World>")
                .containsEntry("excerpt", "Some text.")
                .containsEntry("tags", List.of("java", "web"));
        assertThat(response.getContentAsString())
                .containsPattern("\"publishedAt\":\"\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d+)?Z\"");
    }

    @Test
    void theListIsNewestFirstAndPaged() throws Exception {
        for (int i = 0; i < 21; i++) {
            publish(ada, draft(ada, "Post", "body"), "post-" + i);
        }

        assertThat(slugs(call(ADA)))
                .hasSize(20)
                .startsWith("post-20", "post-19")
                .doesNotContain("post-0");
        assertThat(slugs(call(ADA + "?page=1"))).containsExactly("post-0");
        MockHttpServletResponse pastTheEnd = call(ADA + "?page=1000000");
        assertThat(pastTheEnd.getStatus()).isEqualTo(200);
        assertThat(slugs(pastTheEnd)).isEmpty();
    }

    @Test
    void aSiteWithoutPublishedPostsHasAnEmptyList() throws Exception {
        MockHttpServletResponse response = call(ADA);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(slugs(response)).isEmpty();
    }

    // --- one post ------------------------------------------------------------------------------

    @Test
    void aPostHasItsMetadataAndSanitizedHtml() throws Exception {
        publish(ada, draft(ada, "Hello", "Some *text*. <script>x</script>"), "hello");

        MockHttpServletResponse response = call(ADA + "/hello");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("public, no-cache");
        assertThat(json(response))
                .containsOnlyKeys("slug", "title", "excerpt", "tags", "publishedAt", "updatedAt", "html")
                .containsEntry("title", "Hello");
        assertThat(json(response).get("html").toString())
                .contains("<em>text</em>")
                .doesNotContain("<script");
    }

    @Test
    void readersSeeAnEditOnlyAfterItIsPublished() throws Exception {
        UUID id = draft(ada, "First", "one");
        publish(ada, id, "post");
        Map<String, Object> before = json(call(ADA + "/post"));

        save(ada, id, "Second", "two");
        assertThat(json(call(ADA + "/post"))).isEqualTo(before);

        publish(ada, id, "");
        assertThat(json(call(ADA + "/post")))
                .containsEntry("title", "Second")
                .containsEntry("publishedAt", before.get("publishedAt"))
                .doesNotContainEntry("updatedAt", before.get("updatedAt"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unpublish", "delete"})
    void aPostIsGoneAtOnceAfterATakedown(String action) throws Exception {
        UUID id = draft(ada, "Title", "body");
        publish(ada, id, "gone");
        assertThat(call(ADA + "/gone").getStatus()).isEqualTo(200);

        assertThat(form(ada, "/posts/" + id + "/" + action, id)).isEqualTo(302);

        assertThat(call(ADA + "/gone").getStatus()).isEqualTo(404);
        assertThat(slugs(call(ADA))).isEmpty();
    }

    @Test
    void aSiteKeyGivesOnlyThatSitesPostsAlsoWithTheSameSlug() throws Exception {
        publish(ada, draft(ada, "By Ada", "body"), "same");
        publish(grace, draft(grace, "By Grace", "body"), "same");
        publish(grace, draft(grace, "Only Grace", "body"), "only-grace");

        assertThat(json(call(ADA + "/same"))).containsEntry("title", "By Ada");
        assertThat(json(call(GRACE + "/same"))).containsEntry("title", "By Grace");
        assertThat(slugs(call(ADA))).containsExactly("same");
        assertThat(call(ADA + "/only-grace").getStatus()).isEqualTo(404);
    }

    // --- errors --------------------------------------------------------------------------------

    @Test
    void everythingThatIsNotPublicGivesTheSame404() throws Exception {
        UUID unpublished = draft(ada, "Taken down", "body");
        publish(ada, unpublished, "taken-down");
        form(ada, "/posts/" + unpublished + "/unpublish", unpublished);
        draft(ada, "Draft", "body");

        for (String path : List.of(
                ADA + "/taken-down",
                ADA + "/draft",
                ADA + "/unknown",
                "/api/v1/sites/unknown/posts",
                "/api/v1/sites/" + ada.siteId() + "/posts/unknown")) {
            // A browser's address bar asks for HTML. The error is still not the writer's error page.
            MockHttpServletResponse response = send(get(path).accept("text/html"));

            assertThat(response.getStatus()).as(path).isEqualTo(404);
            assertThat(response.getContentType()).isEqualTo("application/problem+json");
            Map<String, Object> problem = json(response);
            assertThat(problem.remove("instance")).isIn(null, path);
            assertThat(problem).isEqualTo(Map.of("title", "Not Found", "status", 404));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1000001", "3000000000", "one"})
    void aPageOutOfRangeGives400(String page) throws Exception {
        MockHttpServletResponse response = call(ADA + "?page=" + page);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString()).doesNotContain("Exception", "java.");
    }

    // --- caching -------------------------------------------------------------------------------

    @Test
    void anUnchangedAnswerIs304UntilChangesArePublished() throws Exception {
        UUID id = draft(ada, "Title", "one");
        publish(ada, id, "post");
        for (String path : List.of(ADA, ADA + "/post")) {
            String etag = call(path).getHeader("ETag");
            assertThat(etag).isNotBlank();
            MockHttpServletResponse again = send(get(path).header("If-None-Match", etag));
            assertThat(again.getStatus()).isEqualTo(304);
            assertThat(again.getContentAsByteArray()).isEmpty();
        }
        String old = call(ADA + "/post").getHeader("ETag");

        save(ada, id, "Title", "two");
        publish(ada, id, "");

        assertThat(send(get(ADA + "/post").header("If-None-Match", old)).getStatus())
                .isEqualTo(200);
    }

    // --- access --------------------------------------------------------------------------------

    @Test
    void readingNeedsNoSignInAndLeavesNoSession() throws Exception {
        var result = mvc.perform(get(ADA)).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    @Test
    void nothingButReadingIsAllowedAlsoForASignedInWriter() throws Exception {
        assertThat(send(post(ADA)).getStatus()).isEqualTo(403);
        assertThat(send(post(ADA).with(ada.signedIn()).with(csrf())).getStatus())
                .isEqualTo(403);
    }

    @Test
    void otherOriginsMayReadTheApiButNotTheWritersPages() throws Exception {
        String origin = "https://portfolio.example";

        MockHttpServletResponse api = send(get(ADA).header("Origin", origin));
        assertThat(api.getHeader("Access-Control-Allow-Origin")).isEqualTo("*");
        assertThat(api.getHeader("Access-Control-Allow-Credentials")).isNull();
        assertThat(send(options(ADA).header("Origin", origin).header("Access-Control-Request-Method", "DELETE"))
                        .getStatus())
                .isEqualTo(403);

        MockHttpServletResponse page = send(get("/posts").with(ada.signedIn()).header("Origin", origin));
        assertThat(page.getStatus()).isEqualTo(200);
        assertThat(page.getHeader("Access-Control-Allow-Origin")).isNull();
    }

    // --- the contract --------------------------------------------------------------------------

    @Test
    void theGeneratedDescriptionMatchesTheContract() throws Exception {
        assertThat(call("/v3/api-docs").getStatus()).isEqualTo(302); // only for signed-in writers

        Map<String, Object> generated = json(send(get("/v3/api-docs").with(ada.signedIn())));
        Map<String, Object> contract = new Yaml().load(Files.readString(Path.of("specs/005-public-api.openapi.yaml")));

        assertThat(outline(generated)).isEqualTo(outline(contract));
    }

    /** Per operation: its id, parameters, and the fields of each answer. Texts and examples may differ. */
    private static Map<String, Object> outline(Map<String, Object> api) {
        Map<String, Object> outline = new TreeMap<>();
        map(api.get("paths"))
                .forEach((path, item) -> map(item).forEach((method, operation) -> {
                    if (method.equals("parameters")) {
                        return;
                    }
                    List<Map<String, Object>> parameters =
                            new ArrayList<>(maps(map(item).get("parameters")));
                    parameters.addAll(maps(map(operation).get("parameters")));
                    TreeSet<String> names = new TreeSet<>();
                    for (Map<String, Object> parameter : parameters) {
                        Map<String, Object> resolved = resolve(api, parameter);
                        Map<String, Object> schema = map(resolved.get("schema"));
                        names.add("%s %s %s %s-%s"
                                .formatted(
                                        resolved.get("in"),
                                        resolved.get("name"),
                                        schema.get("type"),
                                        schema.get("minimum"),
                                        schema.get("maximum")));
                    }
                    Map<String, Object> responses = new TreeMap<>();
                    map(map(operation).get("responses")).forEach((status, response) -> {
                        Object content = resolve(api, map(response)).get("content");
                        Map<String, Object> bodies = new TreeMap<>();
                        if (content != null) {
                            map(content)
                                    // The fields of problem details are fixed by RFC 9457.
                                    .forEach((type, body) -> bodies.put(
                                            type,
                                            type.equals("application/problem+json")
                                                    ? "problem"
                                                    : fields(api, map(map(body).get("schema")))));
                        }
                        responses.put(status, bodies);
                    });
                    outline.put(
                            method + " " + path,
                            List.of(String.valueOf(map(operation).get("operationId")), names, responses));
                }));
        return outline;
    }

    private static Object fields(Map<String, Object> api, Map<String, Object> reference) {
        Map<String, Object> schema = resolve(api, reference);
        if ("array".equals(schema.get("type"))) {
            return List.of(fields(api, map(schema.get("items"))));
        }
        Map<String, Object> fields = new TreeMap<>();
        for (Map<String, Object> part : maps(schema.get("allOf"))) {
            fields.putAll(map(fields(api, part)));
        }
        if (schema.get("properties") != null) {
            map(schema.get("properties")).forEach((name, field) -> fields.put(name, fields(api, map(field))));
        }
        return fields.isEmpty() ? schema.get("type") + " " + schema.get("format") : fields;
    }

    private static Map<String, Object> resolve(Map<String, Object> api, Map<String, Object> value) {
        if (!(value.get("$ref") instanceof String reference)) {
            return value;
        }
        Object target = api;
        for (String key : reference.substring(2).split("/")) {
            target = map(target).get(key);
        }
        return map(target);
    }
}
