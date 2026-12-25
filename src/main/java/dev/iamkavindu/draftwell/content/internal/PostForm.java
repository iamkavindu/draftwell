package dev.iamkavindu.draftwell.content.internal;

/**
 * What the editor sends. Tags are one comma-separated string. Missing fields read as empty. The
 * version is the one the page loaded, or the one in the last save answer.
 */
record PostForm(String title, String markdown, String tags, String excerpt, Long version) {

    PostForm {
        title = title == null ? "" : title;
        markdown = markdown == null ? "" : markdown;
        tags = tags == null ? "" : tags;
        excerpt = excerpt == null ? "" : excerpt;
    }

    static PostForm of(Post post) {
        return new PostForm(
                post.getTitle(),
                post.getMarkdown(),
                String.join(", ", post.getTags()),
                post.getExcerpt(),
                post.getVersion());
    }
}
