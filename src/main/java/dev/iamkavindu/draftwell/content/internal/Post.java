package dev.iamkavindu.draftwell.content.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A writer's working copy of a post. Always read and written together with its site id. */
@Entity
@Table(name = "post")
class Post {

    @Id
    private UUID id;

    @Column(name = "site_id", nullable = false, updatable = false)
    private UUID siteId;

    @Column(nullable = false)
    private String title = "";

    @Column(nullable = false)
    private String markdown = "";

    private String excerpt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, length = 50)
    private List<String> tags = new ArrayList<>();

    @Column(nullable = false)
    private String status = "DRAFT";

    @Column(length = 80)
    private String slug;

    @Column(name = "first_published_at")
    private Instant firstPublishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    protected Post() {}

    static Post draft(UUID siteId, Instant now) {
        Post post = new Post();
        post.id = UUID.randomUUID();
        post.siteId = siteId;
        post.createdAt = now;
        post.updatedAt = now;
        return post;
    }

    UUID getId() {
        return id;
    }

    UUID getSiteId() {
        return siteId;
    }

    String getTitle() {
        return title;
    }

    String getMarkdown() {
        return markdown;
    }

    /** The excerpt as typed. A post without one reads as empty. */
    String getExcerpt() {
        return excerpt == null ? "" : excerpt;
    }

    List<String> getTags() {
        return List.copyOf(tags);
    }

    String getStatus() {
        return status;
    }

    /** Null until the first publish. */
    String getSlug() {
        return slug;
    }

    Instant getFirstPublishedAt() {
        return firstPublishedAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }

    long getVersion() {
        return version == null ? 0 : version;
    }

    void setTitle(String title) {
        this.title = title;
    }

    void setMarkdown(String markdown) {
        this.markdown = markdown;
    }

    void setExcerpt(String excerpt) {
        this.excerpt = excerpt;
    }

    void setTags(List<String> tags) {
        this.tags = new ArrayList<>(tags);
    }

    /** The slug and publish date are set the first time and then kept. */
    void publish(String slug, Instant now) {
        if (this.slug == null) {
            this.slug = slug;
            this.firstPublishedAt = now;
        }
        this.status = PostStatus.PUBLISHED;
    }

    void unpublish() {
        this.status = PostStatus.UNPUBLISHED;
    }

    void touch(Instant now) {
        this.updatedAt = now;
    }
}
