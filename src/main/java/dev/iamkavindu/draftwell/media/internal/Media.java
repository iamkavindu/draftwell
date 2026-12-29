package dev.iamkavindu.draftwell.media.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An uploaded image. The picture itself is in {@link ImageStorage}, under {@link #key}. */
@Entity
@Table(name = "media")
class Media {

    @Id
    private UUID id;

    @Column(name = "site_id", nullable = false, updatable = false)
    private UUID siteId;

    @Column(name = "content_type", nullable = false, updatable = false)
    private String contentType;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Media() {}

    static Media of(UUID siteId, String contentType, Instant now) {
        Media media = new Media();
        media.id = UUID.randomUUID();
        media.siteId = siteId;
        media.contentType = contentType;
        media.createdAt = now;
        return media;
    }

    UUID getId() {
        return id;
    }

    String key() {
        return id + (contentType.equals("image/png") ? ".png" : ".jpg");
    }
}
