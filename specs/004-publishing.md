# Spec 004: Preview and publishing

## Goal
A writer previews a post, publishes it, updates it and takes it down. What readers see changes only when the writer says so. The public API that serves it is spec 005.

## Defaults
Chosen for this spec. Change them here before building.

| What | Default |
|---|---|
| Slug | up to 80 characters: `a-z`, `0-9` and single hyphens |
| Generated excerpt | first paragraph, cut at a word to 200 characters |
| Raw HTML in Markdown | shown as text, not rendered |
| Images | `http` and `https` links, and uploaded images (`specs/006-images.md`) |
| Publish date | the first publish, kept when republishing or publishing again after a takedown |
| Deleting a published post | allowed, and takes it down at once |

## Behaviour

### Preview
- The editor gets a "Preview" button. It saves first, then opens `GET /posts/{id}/preview`. If the save fails, the writer stays in the editor.
- The preview shows the saved post as readers would get it: title, tags, excerpt and rendered body. It uses the same rendering as publishing.
- This page is where publishing happens, so what was checked is what goes out.

### Slug
- Before the first publish, the preview has a slug field. It suggests one from the title, adding `-2`, `-3` and so on if taken.
- A title with no Latin letters or digits gives an empty suggestion, and the writer types one.
- The slug is stored on publishing and never changes after that, also after unpublishing. The page then shows it as plain text.
- Slugs are unique per site. Deleting a post frees its slug.

### Publish and republish
- `POST /posts/{id}/publish` with the previewed version and, the first time, the slug. The button says "Publish", or "Publish changes" when the post is already public. When nothing changed since the last publish there is no button, and the page says that readers have the latest version.
- Title and body must not be blank, and the slug must be valid and free. Otherwise: 422, nothing changes, and the message sits by the field. For a blank title or body it links back to the editor.
- Post edited since the preview was opened: 409, nothing is published, and the page shows the new preview with a message to check it again.
- A blank excerpt is generated for readers only. The writer's own field stays blank.
- After publishing, the writer returns to the editor with a confirmation.
- Saving and autosave still never change what readers see.

### Unpublish
- The editor of a published post has an "Unpublish" button. It asks first, saying that links to the post will stop working.
- `POST /posts/{id}/unpublish` removes the public copy at once and keeps the post. It can be published again with the same slug and publish date.
- Unpublishing a post that is not public changes nothing and is not an error.

### Status
The list and the editor show one of:
- Draft
- Published
- Published, with changes not yet public
- Unpublished

### Deleting
Deleting works in every status and removes the public copy in the same step. For a published post, the question also says that it disappears for readers and suggests unpublishing instead.

## Design
- Code lives in `content.internal`, and every query includes the site ID. Another writer's post gives 404 on every route here.
- Next free Flyway number, `V3__publishing.sql` if `V2` is the latest:
  ```sql
  alter table post
    add column slug varchar(80),
    add column first_published_at timestamptz,
    add constraint post_site_slug_key unique (site_id, slug),
    add constraint post_id_site_key unique (id, site_id);

  create table published_post (
    post_id        uuid primary key,
    site_id        uuid not null,
    slug           varchar(80) not null,
    title          text not null,
    excerpt        text not null,
    markdown       text not null,
    html           text not null,
    tags           varchar(50)[] not null,
    published_at   timestamptz not null,
    republished_at timestamptz not null,
    foreign key (post_id, site_id) references post (id, site_id) on delete cascade,
    unique (site_id, slug)
  );
  create index on published_post (site_id, published_at desc, post_id);
  create index on published_post using gin (tags);
  ```
  The cascade lets the delete query from spec 003 stay as it is.
- Publishing is one transaction: lock the post, check the version, render, write `published_post`, update `post`. Every publish raises the post's version, so a save or unpublish at the same moment cannot slip past it.
- Two posts can claim a slug at the same moment. Treat a violation of `post_site_slug_key` as "slug taken" (422), not as a server error.
- Publishing and unpublishing leave `post.updated_at` alone. "Changes not yet public" means `post.updated_at` is later than `published_post.republished_at`.
- **Preview button:** a second submit button in the editor form, `name="then" value="preview"`, after Save so that Enter still saves. It goes through the existing save queue. A successful save with that value answers with an `HX-Redirect` header to the preview.
- The preview, publish and unpublish requests are ordinary pages and forms, without htmx.

### Rendering
One component turns Markdown into safe HTML, for preview and publishing alike:
1. commonmark with the tables extension and `escapeHtml(true)`.
2. OWASP sanitizer with an allowlist: paragraphs, line breaks, rules, headings, emphasis, code, quotes, lists, links, images and tables.
   - Links: `http`, `https`, `mailto` and relative. Images: `http` and `https`. Both may have a `title`, and images an `alt`.
   - Keep `class="language-…"` on `code` so the consuming site can highlight code, `start` on `ol`, and `align` on table cells.
3. The result is the only thing in the app that may be output with `th:utext`.

The sanitizer rewrites some characters, such as `=` to `&#61;`, and puts an empty comment inside `{{`. Browsers show both correctly, so compare parsed HTML in tests, not strings.

For the excerpt, collect the text and code of the first top-level paragraph that has any, without image descriptions. Do not use `TextContentRenderer`: it adds quotes and link addresses.

## Out of scope
Public API, image uploads, `media:` references, changing a published slug, version history, scheduled publishing, live preview while typing, syntax highlighting.

## Done when
`./mvnw clean verify` passes with tests for:
- publishing stores a snapshot with the slug, rendered HTML and publish date
- a save after publishing leaves the snapshot unchanged and shows changes not yet public; publishing again updates it and keeps the slug and publish date
- unpublishing removes the snapshot; publishing again keeps the slug and publish date
- deleting a published post removes the snapshot
- a stale version, blank title, blank body, invalid slug or taken slug publishes nothing
- two sites can use the same slug
- slug suggestions: accents, symbols, a title without Latin letters, a taken slug
- a slug sent for an already published post is ignored
- a blank excerpt is generated without Markdown, link addresses or a cut word, and the post's own excerpt stays blank
- rendering: a table, a fenced code block with its language and a relative link survive; a script tag, a `javascript:` link and a `data:` image do no harm
- another writer's post returns 404 for preview, publish and unpublish, and is unchanged
- publish and unpublish without a CSRF token are refused
- a save with `then=preview` redirects only when it succeeded

Manual checks with the `local` profile:
1. Type and click Preview straight away: the preview has the last words typed.
2. Open the preview, edit the post in another tab, then publish: nothing goes out and the page asks you to check again.
3. Publish, edit, and look at the list: it shows changes not yet public.
4. Run `emil:break-ui` on the preview with a long title, a wide table and a long line of code. Only the table and the code may scroll sideways. `uv run seed.py --edge-cases` in `data/` adds a post with a long title; add the table and the code to it by hand.
