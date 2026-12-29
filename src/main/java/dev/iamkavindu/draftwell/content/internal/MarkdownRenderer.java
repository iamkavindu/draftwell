package dev.iamkavindu.draftwell.content.internal;

import dev.iamkavindu.draftwell.media.MediaApi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.stereotype.Component;

/**
 * Turns Markdown into safe HTML, for preview and publishing alike. The result of {@link #html} is
 * the only thing in the app that may be output with {@code th:utext}.
 */
@Component
class MarkdownRenderer {

    static final int EXCERPT_LENGTH = 200;

    /** How an uploaded image is written in Markdown: this and its id. */
    private static final String MEDIA = "media:";

    private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create());

    // The limit on nested quotes and lists stops a long row of ">" from overflowing the stack.
    // shortcut: a wide table with short rows can still grow to many times its size, cap the output
    // before opening registration to writers nobody knows.
    private static final Parser PARSER =
            Parser.builder().extensions(EXTENSIONS).maxOpenBlockParsers(100).build();
    private static final HtmlRenderer HTML =
            HtmlRenderer.builder().extensions(EXTENSIONS).escapeHtml(true).build();

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "hr", "h1", "h2", "h3", "h4", "h5", "h6", "em", "strong")
            .allowElements("code", "pre", "blockquote", "ul", "ol", "li", "a", "img")
            .allowElements("table", "thead", "tbody", "tr", "th", "td")
            // Relative addresses need no protocol and stay allowed.
            .allowUrlProtocols("http", "https", "mailto")
            .allowAttributes("href")
            .onElements("a")
            // Narrower than links: no mailto and nothing relative.
            .allowAttributes("src")
            .matching(Pattern.compile("(?i)https?://.*"))
            .onElements("img")
            .allowAttributes("title")
            .onElements("a", "img")
            .allowAttributes("alt")
            .onElements("img")
            .allowAttributes("class")
            .matching(Pattern.compile("language-[^\\s]+"))
            .onElements("code")
            .allowAttributes("start")
            .matching(Pattern.compile("[0-9]+"))
            .onElements("ol")
            .allowAttributes("align")
            .matching(Pattern.compile("left|center|right"))
            .onElements("th", "td")
            .toFactory();

    private final MediaApi media;

    MarkdownRenderer(MediaApi media) {
        this.media = media;
    }

    /**
     * @param html safe HTML
     * @param imageMissing true if the text has an uploaded image that the site does not have
     */
    record Rendered(String html, boolean imageMissing) {}

    /** Uploaded images get their public address, if they belong to the site. */
    Rendered html(String markdown, UUID siteId) {
        Node document = PARSER.parse(markdown);
        boolean imageMissing = !addressImages(document, siteId);
        return new Rendered(POLICY.sanitize(HTML.render(document)), imageMissing);
    }

    /** False if an image was not found. It keeps its {@code media:} address, which the sanitizer drops. */
    private boolean addressImages(Node document, UUID siteId) {
        List<Image> images = new ArrayList<>();
        document.accept(new AbstractVisitor() {
            @Override
            public void visit(Image image) {
                if (image.getDestination().startsWith(MEDIA)) {
                    images.add(image);
                }
                visitChildren(image);
            }
        });
        Map<Image, UUID> ids = new HashMap<>();
        for (Image image : images) {
            try {
                ids.put(image, UUID.fromString(image.getDestination().substring(MEDIA.length())));
            } catch (IllegalArgumentException e) {
                // Not an id, so there is no such image.
            }
        }
        Map<UUID, String> addresses = media.addresses(siteId, Set.copyOf(ids.values()));
        boolean allFound = true;
        for (Image image : images) {
            String address = ids.containsKey(image) ? addresses.get(ids.get(image)) : null;
            if (address == null) {
                allFound = false;
            } else {
                image.setDestination(address);
            }
        }
        return allFound;
    }

    /**
     * The text of the first top-level paragraph that has any, cut at a word to {@value
     * #EXCERPT_LENGTH} characters. Empty if there is none.
     */
    String excerpt(String markdown) {
        for (Node node = PARSER.parse(markdown).getFirstChild(); node != null; node = node.getNext()) {
            if (node instanceof Paragraph) {
                String text = textOf(node);
                if (!text.isEmpty()) {
                    return cut(text);
                }
            }
        }
        return "";
    }

    private static String textOf(Node paragraph) {
        StringBuilder text = new StringBuilder();
        paragraph.accept(new AbstractVisitor() {
            @Override
            public void visit(Text node) {
                text.append(node.getLiteral());
            }

            @Override
            public void visit(Code node) {
                text.append(node.getLiteral());
            }

            @Override
            public void visit(SoftLineBreak node) {
                text.append(' ');
            }

            @Override
            public void visit(HardLineBreak node) {
                text.append(' ');
            }

            @Override
            public void visit(Image image) {
                // Its description stands in for the picture. It is not part of the text.
            }

            @Override
            public void visit(Link link) {
                // <https://example.com> has the address as its text. That is not wanted either.
                if (link.getFirstChild() instanceof Text child
                        && (link.getDestination().equals(child.getLiteral())
                                || link.getDestination().equals("mailto:" + child.getLiteral()))) {
                    return;
                }
                visitChildren(link);
            }
        });
        return text.toString().replaceAll("\\s+", " ").strip();
    }

    private static String cut(String text) {
        if (text.codePointCount(0, text.length()) <= EXCERPT_LENGTH) {
            return text;
        }
        int end = text.offsetByCodePoints(0, EXCERPT_LENGTH);
        int space = text.lastIndexOf(' ', end);
        // Text without spaces has no word to keep whole.
        return text.substring(0, space > 0 ? space : end);
    }
}
