package dev.iamkavindu.draftwell.content.internal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Like {@link PostRepository}: every method takes the site id. */
interface PublishedPostRepository extends JpaRepository<PublishedPost, UUID> {

    Optional<PublishedPost> findByPostIdAndSiteId(UUID postId, UUID siteId);

    /** Only the date. The copy holds the whole text twice, and every save asks for this. */
    @Query("select s.republishedAt from PublishedPost s where s.postId = :postId and s.siteId = :siteId")
    Optional<Instant> findRepublishedAt(@Param("postId") UUID postId, @Param("siteId") UUID siteId);
}
