package dev.iamkavindu.draftwell.content.internal;

import dev.iamkavindu.draftwell.identity.IdentityApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Preview, publish and unpublish. Saving a post never comes here. */
@Service
class PublishingService {

    static final String SLUG_TAKEN = "Another post already uses this slug. Choose a different one.";

    private final PostRepository posts;
    private final PublishedPostRepository published;
    private final MarkdownRenderer renderer;
    private final IdentityApi identity;
    private final EntityManager entityManager;

    PublishingService(
            PostRepository posts,
            PublishedPostRepository published,
            MarkdownRenderer renderer,
            IdentityApi identity,
            EntityManager entityManager) {
        this.posts = posts;
        this.published = published;
        this.renderer = renderer;
        this.identity = identity;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    Preview preview(UUID id) {
        UUID siteId = identity.currentSiteId();
        Post post = posts.findByIdAndSiteId(id, siteId).orElseThrow(PostNotFoundException::new);
        MarkdownRenderer.Rendered body = renderer.html(post.getMarkdown(), siteId);
        boolean slugFixed = post.getSlug() != null;
        String slug = slugFixed
                ? post.getSlug()
                : Slugs.suggest(post.getTitle(), s -> posts.existsBySiteIdAndSlug(siteId, s));
        boolean isPublished = PostStatus.PUBLISHED.equals(post.getStatus());
        boolean upToDate = isPublished
                && !PostStatus.hasChanges(
                        post.getUpdatedAt(),
                        published.findRepublishedAt(id, siteId).orElse(null));
        return new Preview(
                post.getId(),
                post.getVersion(),
                post.getTitle(),
                post.getTags(),
                excerptFor(post),
                body.html(),
                body.imageMissing(),
                slug,
                slugFixed,
                isPublished,
                upToDate);
    }

    /**
     * Publishes the previewed version. The slug is used only the first time.
     *
     * @throws PostNotFoundException no such post on this site
     * @throws StalePostException the post changed since the preview was opened
     * @throws PublishRejectedException blank title or body, a missing image, or an unusable
     *     slug
     * @throws org.springframework.dao.DataIntegrityViolationException another post took the slug at
     *     the same moment
     */
    @Transactional
    void publish(UUID id, long version, String typedSlug) {
        UUID siteId = identity.currentSiteId();
        // Locked, so an unpublish at the same moment waits, and then removes the copy written here.
        Post post = posts.lockByIdAndSiteId(id, siteId).orElseThrow(PostNotFoundException::new);
        if (version != post.getVersion()) {
            throw new StalePostException();
        }
        String slug = post.getSlug() != null ? post.getSlug() : typedSlug.strip();
        MarkdownRenderer.Rendered body = renderer.html(post.getMarkdown(), siteId);
        check(post, siteId, slug, body.imageMissing());

        // Publishing changes alters nothing on the post itself, so Hibernate would leave the version
        // alone. A save at the same moment could then follow with an edit time from before this
        // publish, and its text would count as public. With a new version it reports a conflict.
        entityManager.lock(post, LockModeType.PESSIMISTIC_FORCE_INCREMENT);

        Instant now = PostService.now();
        post.publish(slug, now);
        // The post first: a slug claimed at the same moment then breaks post_site_slug_key, before
        // published_post is written.
        posts.saveAndFlush(post);
        PublishedPost copy = published.findByPostIdAndSiteId(id, siteId).orElseGet(() -> PublishedPost.of(post));
        copy.update(post, excerptFor(post), body.html(), now);
        published.save(copy);
    }

    /** Removes the public copy. A post that is not public is left as it is. */
    @Transactional
    void unpublish(UUID id) {
        UUID siteId = identity.currentSiteId();
        // Locked, so a save running at the same moment waits and then reports a conflict.
        Post post = posts.lockByIdAndSiteId(id, siteId).orElseThrow(PostNotFoundException::new);
        if (!PostStatus.PUBLISHED.equals(post.getStatus())) {
            return;
        }
        published.findByPostIdAndSiteId(id, siteId).ifPresent(published::delete);
        post.unpublish();
    }

    private void check(Post post, UUID siteId, String slug, boolean imageMissing) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (post.getTitle().isBlank()) {
            errors.put("title", "Add a title before publishing.");
        }
        if (post.getMarkdown().isBlank()) {
            errors.put("body", "Write something in the body before publishing.");
        } else if (imageMissing) {
            errors.put("body", "An image in the body cannot be found. Remove it or add it again.");
        }
        if (post.getSlug() == null) {
            if (!Slugs.isValid(slug)) {
                errors.put(
                        "slug",
                        "Use up to 80 characters: lowercase letters a to z, digits and single hyphens between"
                                + " them.");
            } else if (posts.existsBySiteIdAndSlug(siteId, slug)) {
                errors.put("slug", SLUG_TAKEN);
            }
        }
        if (!errors.isEmpty()) {
            throw new PublishRejectedException(errors);
        }
    }

    private String excerptFor(Post post) {
        return post.getExcerpt().isBlank() ? renderer.excerpt(post.getMarkdown()) : post.getExcerpt();
    }
}
