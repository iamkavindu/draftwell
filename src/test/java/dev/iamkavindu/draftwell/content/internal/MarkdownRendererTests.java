package dev.iamkavindu.draftwell.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import org.junit.jupiter.api.Test;

/** Compares parsed HTML: the sanitizer rewrites some characters. */
class MarkdownRendererTests {

    private static final UUID SITE = UUID.randomUUID();
    private static final UUID IMAGE = UUID.randomUUID();

    private final MarkdownRenderer renderer = new MarkdownRenderer((siteId, ids) -> {
        assertThat(siteId).isEqualTo(SITE);
        return ids.contains(IMAGE) ? Map.of(IMAGE, "https://img.example/a.png") : Map.of();
    });

    private MarkdownRenderer.Rendered render(String markdown) {
        return renderer.html(markdown, SITE);
    }

    /** The sanitizer writes well-formed markup, so the JDK's XML parser can read it. */
    private String read(String markdown, String xpath) throws Exception {
        String xml = "<body>" + render(markdown).html() + "</body>";
        var document = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return XPathFactory.newInstance().newXPath().evaluate(xpath, document);
    }

    @Test
    void tablesCodeLanguagesAndRelativeLinksSurvive() throws Exception {
        String markdown = """
        | a | b |
        |:--|--:|
        | 1 | 2 |

        ```java
        var x = "{{y}}";
        ```

        [next](/posts/next "Next one") [mail](mailto:a@example.com)

        3. three

        ![alt text](https://example.com/a.png "A")
        """;

        assertThat(read(markdown, "count(//table/tbody/tr/td)")).isEqualTo("2");
        assertThat(read(markdown, "//th[1]/@align")).isEqualTo("left");
        assertThat(read(markdown, "//pre/code/@class")).isEqualTo("language-java");
        assertThat(read(markdown, "//pre/code")).isEqualTo("var x = \"{{y}}\";\n");
        assertThat(read(markdown, "//a[@title='Next one']/@href")).isEqualTo("/posts/next");
        assertThat(read(markdown, "count(//a[@href='mailto:a@example.com'])")).isEqualTo("1");
        assertThat(read(markdown, "//ol/@start")).isEqualTo("3");
        assertThat(read(markdown, "//img[@alt='alt text'][@title='A']/@src")).isEqualTo("https://example.com/a.png");
    }

    @Test
    void scriptsAndUnsafeAddressesDoNoHarm() throws Exception {
        String markdown = """
        <script>alert(1)</script>

        <img src=x onerror=alert(2)>

        [click](javascript:alert(3)) ![d](data:image/png;base64,AAAA) ![r](/a.png)

        ![m](mailto:a@example.com)
        """;

        assertThat(read(markdown, "count(//script | //@src | //@onerror | //@href)"))
                .isEqualTo("0");
        // Raw HTML is shown as text.
        assertThat(read(markdown, "/body"))
                .contains("<script>alert(1)</script>")
                .contains("click");
    }

    @Test
    void anUploadedImageGetsItsAddress() throws Exception {
        String markdown = """
        ![A cat](media:%1$s "Cat") and [![inside a link](media:%1$s)](/x)

        `![](media:%1$s)`
        """.formatted(IMAGE);

        assertThat(render(markdown).imageMissing()).isFalse();
        assertThat(read(markdown, "//img[@alt='A cat'][@title='Cat']/@src")).isEqualTo("https://img.example/a.png");
        assertThat(read(markdown, "//a/img/@src")).isEqualTo("https://img.example/a.png");
        assertThat(read(markdown, "//code")).isEqualTo("![](media:" + IMAGE + ")");
    }

    @Test
    void anImageThatIsNotThereIsReported() throws Exception {
        for (String id : new String[] {UUID.randomUUID().toString(), "cat.png", ""}) {
            String markdown = "![a](media:" + id + ") ![b](media:" + IMAGE + ")";

            assertThat(render(markdown).imageMissing()).as(id).isTrue();
            assertThat(read(markdown, "count(//@src)")).isEqualTo("1");
        }
        assertThat(render("![a](https://example.com/a.png)").imageMissing()).isFalse();
    }

    @Test
    void veryDeepNestingDoesNotOverflowTheStack() {
        String quotes = ">".repeat(PostService.BODY_MAX);

        assertThat(render(quotes).html()).contains("<blockquote>");
        assertThat(renderer.excerpt(quotes)).isEmpty();
    }

    @Test
    void theExcerptIsPlainTextOfTheFirstParagraphThatHasAny() {
        assertThat(renderer.excerpt("""
                # Heading

                > quoted

                - item

                Some **bold** `code` and [a link](https://example.com/x)
                <https://example.com/y> on two lines.

                Second paragraph.
                """)).isEqualTo("Some bold code and a link on two lines.");
        assertThat(renderer.excerpt("# Only a heading")).isEmpty();
    }

    @Test
    void theExcerptLeavesOutImageDescriptions() {
        assertThat(renderer.excerpt("![Cover photo](https://example.com/a.png)\n\nReal text."))
                .isEqualTo("Real text.");
        assertThat(renderer.excerpt("Before ![a cat](https://example.com/a.png) after."))
                .isEqualTo("Before after.");
    }

    @Test
    void aLongExcerptIsCutAtAWord() {
        String words = "abcdefghi ".repeat(30);

        assertThat(renderer.excerpt(words)).isEqualTo("abcdefghi ".repeat(20).strip());
        assertThat(renderer.excerpt("x".repeat(250))).hasSize(200);
        assertThat(renderer.excerpt("😀".repeat(250))).isEqualTo("😀".repeat(200));
    }
}
