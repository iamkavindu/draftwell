package dev.iamkavindu.draftwell.media.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every query takes the site id. */
interface MediaRepository extends JpaRepository<Media, UUID> {

    List<Media> findBySiteIdAndIdIn(UUID siteId, Collection<UUID> ids);
}
