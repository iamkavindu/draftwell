package dev.iamkavindu.draftwell.content.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Like {@link PostRepository}: every method takes the site id. */
interface PublishedPostRepository extends JpaRepository<PublishedPost, UUID> {

    Optional<PublishedPost> findByPostIdAndSiteId(UUID postId, UUID siteId);
}
