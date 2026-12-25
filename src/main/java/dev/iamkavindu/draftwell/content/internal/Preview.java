package dev.iamkavindu.draftwell.content.internal;

import java.util.List;
import java.util.UUID;

/**
 * The saved post as readers would get it.
 *
 * @param html safe HTML from {@link MarkdownRenderer}
 * @param slug the stored slug, or a suggestion before the first publish
 * @param slugFixed true once the post has been published, when the slug can no longer change
 * @param published true while there is a public copy
 */
record Preview(
        UUID postId,
        long version,
        String title,
        List<String> tags,
        String excerpt,
        String html,
        String slug,
        boolean slugFixed,
        boolean published) {}
