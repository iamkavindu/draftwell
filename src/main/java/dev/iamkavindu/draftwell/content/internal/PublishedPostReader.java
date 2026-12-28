package dev.iamkavindu.draftwell.content.internal;

import dev.iamkavindu.draftwell.content.ContentApi;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class PublishedPostReader implements ContentApi {

    private static final int PAGE_SIZE = 20;

    private final PublishedPostRepository published;

    PublishedPostReader(PublishedPostRepository published) {
        this.published = published;
    }

    @Override
    public Page<ContentApi.PostSummary> publishedPosts(UUID siteId, int page) {
        return published.findSummaries(siteId, PageRequest.of(page, PAGE_SIZE));
    }

    @Override
    public Optional<ContentApi.Post> publishedPost(UUID siteId, String slug) {
        return published.findBySiteIdAndSlug(siteId, slug);
    }
}
