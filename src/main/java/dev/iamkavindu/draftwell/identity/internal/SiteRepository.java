package dev.iamkavindu.draftwell.identity.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SiteRepository extends JpaRepository<Site, UUID> {

    Optional<Site> findByOwnerId(UUID ownerId);

    Optional<Site> findBySiteKey(String siteKey);
}
