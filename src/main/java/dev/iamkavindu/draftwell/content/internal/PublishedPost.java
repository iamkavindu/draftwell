package dev.iamkavindu.draftwell.content.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The snapshot readers see. Only publishing writes it. */
@Entity
@Table(name = "published_post")
class PublishedPost {

    @Id
    @Column(name = "post_id")
    private UUID postId;

    @Column(name = "site_id", nullable = false, updatable = false)
    private UUID siteId;

    @Column(nullable = false, length = 80)
    private String slug;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String excerpt;

    @Column(nullable = false)
    private String markdown;

    @Column(nullable = false)
    private String html;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, length = 50)
    private List<String> tags;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "republished_at", nullable = false)
    private Instant republishedAt;

    protected PublishedPost() {}

    static PublishedPost of(Post post) {
        PublishedPost published = new PublishedPost();
        published.postId = post.getId();
        published.siteId = post.getSiteId();
        return published;
    }

    /** Replaces what readers see with the post as it is now. */
    void update(Post post, String excerpt, String html, Instant now) {
        this.slug = post.getSlug();
        this.title = post.getTitle();
        this.excerpt = excerpt;
        this.markdown = post.getMarkdown();
        this.html = html;
        this.tags = new ArrayList<>(post.getTags());
        this.publishedAt = post.getFirstPublishedAt();
        this.republishedAt = now;
    }

    String getSlug() {
        return slug;
    }

    String getTitle() {
        return title;
    }

    String getExcerpt() {
        return excerpt;
    }

    String getMarkdown() {
        return markdown;
    }

    String getHtml() {
        return html;
    }

    List<String> getTags() {
        return List.copyOf(tags);
    }

    Instant getPublishedAt() {
        return publishedAt;
    }

    Instant getRepublishedAt() {
        return republishedAt;
    }
}
