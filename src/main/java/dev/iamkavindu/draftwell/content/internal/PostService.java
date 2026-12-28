package dev.iamkavindu.draftwell.content.internal;

import dev.iamkavindu.draftwell.identity.IdentityApi;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PostService {

    static final int PAGE_SIZE = 20;
    /** Keeps the row offset within an int, which is all JPA takes. */
    static final int PAGE_MAX = 1_000_000;

    static final int TITLE_MAX = 200;
    static final int BODY_MAX = 100_000;
    static final int EXCERPT_MAX = 300;
    static final int TAGS_MAX = 10;
    static final int TAG_MAX = 50;

    private final PostRepository posts;
    private final PublishedPostRepository published;
    private final IdentityApi identity;

    PostService(PostRepository posts, PublishedPostRepository published, IdentityApi identity) {
        this.posts = posts;
        this.published = published;
        this.identity = identity;
    }

    @Transactional(readOnly = true)
    Page<PostSummary> list(int page) {
        return posts.findSummaries(identity.currentSiteId(), PageRequest.of(Math.clamp(page, 0, PAGE_MAX), PAGE_SIZE));
    }

    @Transactional
    Post create() {
        return posts.save(Post.draft(identity.currentSiteId(), now()));
    }

    @Transactional(readOnly = true)
    Post get(UUID id) {
        return posts.findByIdAndSiteId(id, identity.currentSiteId()).orElseThrow(PostNotFoundException::new);
    }

    /** The status text for a post, comparing it with its public copy. */
    @Transactional(readOnly = true)
    String statusLabel(Post post) {
        Instant republishedAt = published
                .findRepublishedAt(post.getId(), identity.currentSiteId())
                .orElse(null);
        return PostStatus.label(post.getStatus(), post.getUpdatedAt(), republishedAt);
    }

    /**
     * Saves the form. Hibernate ignores a version set on a managed entity, so the form's version is
     * compared here. A save that changes nothing leaves the version and the edit time alone, and
     * succeeds whatever version it has.
     *
     * @throws PostNotFoundException no such post on this site
     * @throws StalePostException the post changed since the form loaded, and the text differs
     * @throws InvalidPostException a field is over its limit
     */
    @Transactional
    Post save(UUID id, PostForm form) {
        Post post = posts.findByIdAndSiteId(id, identity.currentSiteId()).orElseThrow(PostNotFoundException::new);
        // The title is one line. A pasted line break becomes a space.
        String title = form.title().replaceAll("\\R", " ");
        String markdown = normaliseLineEndings(form.markdown());
        String excerpt = normaliseLineEndings(form.excerpt());
        List<String> tags = normaliseTags(form.tags());

        // Before the version check: if the answer to a save was lost, the page sends the same text
        // again with the old version. That text is already stored, so it is not a conflict.
        if (title.equals(post.getTitle())
                && markdown.equals(post.getMarkdown())
                && excerpt.equals(post.getExcerpt())
                && tags.equals(post.getTags())) {
            return post;
        }
        if (form.version() == null || form.version() != post.getVersion()) {
            throw new StalePostException();
        }

        check("Title", title.length(), TITLE_MAX);
        check("Body", markdown.length(), BODY_MAX);
        check("Excerpt", excerpt.length(), EXCERPT_MAX);
        if (tags.size() > TAGS_MAX) {
            throw new InvalidPostException(
                    "Tags: at most %d tags per post. Remove some and save again.".formatted(TAGS_MAX));
        }
        for (String tag : tags) {
            if (tag.length() > TAG_MAX) {
                throw new InvalidPostException(
                        "Tags: each tag can have at most %d characters. Shorten \"%s\" and save again."
                                .formatted(TAG_MAX, abbreviate(tag)));
            }
        }

        post.setTitle(title);
        post.setMarkdown(markdown);
        // An excerpt nobody has written stays null in the database.
        if (!excerpt.equals(post.getExcerpt())) {
            post.setExcerpt(excerpt);
        }
        post.setTags(tags);
        post.touch(now());
        try {
            // Flush now, so a concurrent save shows up here and not at commit.
            return posts.saveAndFlush(post);
        } catch (OptimisticLockingFailureException e) {
            throw new StalePostException();
        }
    }

    /**
     * One delete query on id and site. It needs no version, so a running autosave cannot block it.
     */
    @Transactional
    void delete(UUID id) {
        if (posts.deleteByIdAndSiteId(id, identity.currentSiteId()) == 0) {
            throw new PostNotFoundException();
        }
    }

    static String normaliseLineEndings(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** Splits on commas, trims, lowercases and removes duplicates, keeping the first of each. */
    static List<String> normaliseTags(String typed) {
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        for (String part : typed.split(",")) {
            String tag = part.strip().toLowerCase(Locale.ROOT);
            if (!tag.isEmpty()) {
                tags.add(tag);
            }
        }
        return new ArrayList<>(tags);
    }

    private static void check(String field, int length, int max) {
        if (length > max) {
            throw new InvalidPostException("%s is %,d characters long. The limit is %,d. Shorten it and save again."
                    .formatted(field, length, max));
        }
    }

    private static String abbreviate(String tag) {
        return tag.length() <= 20 ? tag : tag.substring(0, 20) + "…";
    }

    static Instant now() {
        // PostgreSQL keeps microseconds.
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
