package dev.iamkavindu.draftwell.content.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Every method takes the site id. There is deliberately no unscoped lookup. */
interface PostRepository extends JpaRepository<Post, UUID> {

  Optional<Post> findByIdAndSiteId(UUID id, UUID siteId);

  @Query(
      value =
          """
          select new dev.iamkavindu.draftwell.content.internal.PostSummary(
              p.id, p.title, p.status, p.updatedAt)
          from Post p where p.siteId = :siteId
          order by p.updatedAt desc, p.id desc
          """,
      countQuery = "select count(p) from Post p where p.siteId = :siteId")
  Page<PostSummary> findSummaries(@Param("siteId") UUID siteId, Pageable pageable);

  @Modifying
  @Query("delete from Post p where p.id = :id and p.siteId = :siteId")
  int deleteByIdAndSiteId(@Param("id") UUID id, @Param("siteId") UUID siteId);
}
