package dev.iamkavindu.draftwell.content;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;

/** Public API of the content module: what readers may see. It never shows a writer's working copy. */
public interface ContentApi {

    /** The last page number that can be asked for. Keeps the row offset within an int, which is all JPA takes. */
    int PAGE_MAX = 1_000_000;

    /**
     * Published posts of one site, by first publish date, newest first.
     *
     * @param page from 0 to {@link #PAGE_MAX}
     */
    Page<PostSummary> publishedPosts(UUID siteId, int page);

    /** One published post, or empty if the site has none with this slug. */
    Optional<Post> publishedPost(UUID siteId, String slug);

    /**
     * A post without its content. The texts are plain text, not HTML.
     *
     * @param publishedAt when it was first published
     * @param updatedAt when it was last published
     */
    record PostSummary(
            String slug, String title, String excerpt, List<String> tags, Instant publishedAt, Instant updatedAt) {}

    /**
     * A post with its content.
     *
     * @param html sanitized HTML
     */
    record Post(
            String slug,
            String title,
            String excerpt,
            List<String> tags,
            Instant publishedAt,
            Instant updatedAt,
            String html) {}
}
