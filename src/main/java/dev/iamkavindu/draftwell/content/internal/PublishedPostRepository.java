package dev.iamkavindu.draftwell.content.internal;

import dev.iamkavindu.draftwell.content.ContentApi;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Like {@link PostRepository}: every method takes the site id. */
interface PublishedPostRepository extends JpaRepository<PublishedPost, UUID> {

    Optional<PublishedPost> findByPostIdAndSiteId(UUID postId, UUID siteId);

    /** Only the date. The copy holds the whole text twice, and every save asks for this. */
    @Query("select s.republishedAt from PublishedPost s where s.postId = :postId and s.siteId = :siteId")
    Optional<Instant> findRepublishedAt(@Param("postId") UUID postId, @Param("siteId") UUID siteId);

    /** For readers. Leaves out the two copies of the body, which can be large. */
    @Query(value = """
          select new dev.iamkavindu.draftwell.content.ContentApi$PostSummary(
              s.slug, s.title, s.excerpt, s.tags, s.publishedAt, s.republishedAt)
          from PublishedPost s
          where s.siteId = :siteId
          order by s.publishedAt desc, s.postId
          """, countQuery = "select count(s) from PublishedPost s where s.siteId = :siteId")
    Page<ContentApi.PostSummary> findSummaries(@Param("siteId") UUID siteId, Pageable pageable);

    @Query("""
          select new dev.iamkavindu.draftwell.content.ContentApi$Post(
              s.slug, s.title, s.excerpt, s.tags, s.publishedAt, s.republishedAt, s.html)
          from PublishedPost s
          where s.siteId = :siteId and s.slug = :slug
          """)
    Optional<ContentApi.Post> findBySiteIdAndSlug(@Param("siteId") UUID siteId, @Param("slug") String slug);
}
