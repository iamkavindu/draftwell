package dev.iamkavindu.draftwell.content.internal;

import java.util.List;
import java.util.UUID;

/**
 * The saved post as readers would get it.
 *
 * @param html safe HTML from {@link MarkdownRenderer}
 * @param imageMissing true if the body has an uploaded image that cannot be found
 * @param slug the stored slug, or a suggestion before the first publish
 * @param slugFixed true once the post has been published, when the slug can no longer change
 * @param published true while there is a public copy
 * @param upToDate true if the public copy has everything, so there is nothing to publish
 */
record Preview(
        UUID postId,
        long version,
        String title,
        List<String> tags,
        String excerpt,
        String html,
        boolean imageMissing,
        String slug,
        boolean slugFixed,
        boolean published,
        boolean upToDate) {}
