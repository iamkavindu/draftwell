package dev.iamkavindu.draftwell.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "site")
class Site {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "site_key", nullable = false)
    private String siteKey;

    protected Site() {}

    Site(UUID ownerId, String siteKey) {
        this.ownerId = ownerId;
        this.siteKey = siteKey;
    }

    UUID getId() {
        return id;
    }

    String getSiteKey() {
        return siteKey;
    }
}
