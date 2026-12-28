# Spec 003: Drafts and the editor

## Goal
A signed-in writer creates posts, edits them in Markdown, deletes them, and never silently loses text. Nothing is public yet: publishing is spec 004.

## Limits
Defaults chosen for this spec. Change them here before building.

| What | Limit |
|---|---|
| Autosave | 2 seconds after the last keystroke |
| Title | 200 characters |
| Body | 100,000 characters |
| Excerpt | 300 characters |
| Tags | 10 per post, 50 characters each |
| Post list | 20 per page |

## Behaviour

### Posts
- `GET /posts` lists the writer's own posts, last edited first, with title, status and last edit time. An untitled post shows as "Untitled". With no posts, the page offers to create one. A page number past the end redirects to the last page.
- "New post" is a POST that creates an empty `DRAFT` and redirects to its editor.
- The home page links to the list.
- Another writer's post and a missing post give the same 404, for reading, saving and deleting.
- A failed page request shows an error page with the app's header, what happened and a link to the list. It never shows technical details.

### Editor
- `GET /posts/{id}` edits title, body, tags and excerpt. All may be blank in a draft. The title is one line: a pasted line break becomes a space.
- Tags are typed comma-separated. They are trimmed, lowercased and deduplicated, keeping their order.
- The excerpt is stored as typed. Generating one is part of publishing.
- The body is stored as raw Markdown, with line endings normalised to `\n`. It is only ever shown escaped, in the textarea.

### Deleting
- The editor has a "Delete post" button, away from Save. The list has none, to avoid slips.
- It asks first, naming the post: this cannot be undone. Cancel has the focus.
- Confirming sends `POST /posts/{id}/delete`, removes the row for good and returns to the list with a short confirmation.
- Deleting works whatever version the page has loaded, and does not trigger the unsaved-text warning.
- If the post is still open in another tab, saving there gives 404. That tab keeps its text and shows "Not saved: this post was deleted".

### Saving
- Save button and autosave send the same request to `POST /posts/{id}`. Save just sends it immediately.
- A save that changes nothing leaves the version and last edit time alone. It succeeds with any version, so when the answer to a save is lost, sending the same text again is not a conflict. If the writer typed more in between, it still is.
- After a save, the page shows "Saved" with the time. The text fields are never replaced, so the cursor does not move.
- Over a limit: 422, nothing is saved, and the message names the field.
- Edited elsewhere since this page loaded, and the text differs: 409, nothing is saved, and the message links to the latest version in a new tab. The typed text stays.
- Any other failure (signed out, server error, no network) keeps the typed text and shows "Not saved". If signed out, it says to copy the text before signing in again. If the writer has signed in again since the page loaded (403), it says to copy the text and reload.
- The browser's Back button never brings back old text with a newer version. The form has `autocomplete="off"`, so the page shows what is stored.
- The save state and the Save button stay in view while the page scrolls. "Saved" is not shown next to "Not saved".
- Leaving the page with unsaved text triggers the browser's warning.

## Design
- Code lives in `content.internal`. It gets the current site from `identity`'s public API, and every query includes the site ID.
- Next free Flyway number, `V2__post.sql` if `V1` is the only one:
  ```sql
  create table post (
    id         uuid primary key,
    site_id    uuid not null references site,
    title      text not null default '',
    markdown   text not null default '',
    excerpt    text,
    tags       varchar(50)[] not null default '{}',
    status     text not null default 'DRAFT'
               check (status in ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    version    bigint not null
  );
  create index on post (site_id, updated_at desc);
  ```
  The slug comes with publishing.
- `version` is JPA's `@Version`. The form sends back the version it loaded. Compare it with the entity's version yourself: Hibernate ignores a version set on a managed entity.
- Delete with one query on post ID and site ID, and return 404 if it removed nothing. Loading the entity first could fail on the version check when an autosave is running.
- The delete dialog is an `sl:alert-dialog` whose button submits a separate form through its `form` attribute. Put that form outside the editor form, because HTML forms cannot be nested, and outside the dialog, because Shadleaf only lays out a header and footer that are its direct children.
- Follow `docs/DESIGN.md`, including which design skills to use. If the pages from spec 002 lack the shared header, add it to them.
- Read `.claude/rules/shadleaf.md` and the two htmx guides it names. This is the first spec to use htmx.

### Saving with htmx 4
The form uses `hx-trigger="submit, input delay:2s"` and `hx-sync="this:queue last"`. The response is one status fragment holding the message and the hidden `version` input. Three details are easy to get wrong:

1. **Queued saves carry an old version.** htmx builds the request when it is triggered, not when it is sent. Typing during a slow save would then cause a 409 against yourself. On `htmx:before:request`, set `version` and the four text fields in `event.detail.ctx.request.body` from the form's current values.
2. **htmx 4 swaps error responses too.** Swap only 200, 409 and 422 into the status area (`hx-status:4xx="swap:none"`, `hx-status:5xx="swap:none"`, then the two exceptions). Show "Not saved" on `htmx:response:error` and `htmx:error`.
3. **A signed-out save looks like a success.** The redirect to the sign-in page is followed and returns 200. In `identity`'s security configuration, answer unauthenticated requests that have an `HX-Request` header with 401. Everything else must still redirect to sign-in, including requests without an `Accept: text/html` header. A browser whose session is gone has no valid CSRF token either, so the CSRF check refuses it first: give that refusal the same answer when nobody is signed in.

This logic and the leave-page warning go in one small script under `static/`, loaded with `defer`. Keep the page free of unsaved-text warnings when a save finished after the last keystroke.

## Out of scope
Slugs, preview, publishing, rendering Markdown, images, public API, search, restoring deleted posts.

## Done when
`./mvnw clean verify` passes with tests for:
- creating a post gives an empty draft owned by the current writer's site
- a save stores all four fields, raises the version and normalises tags and line endings
- a save with no changes leaves the version and last edit time alone
- a stale version returns 409 and changes nothing
- a stale version with the text already stored returns 200 and the current version
- each limit returns 422 and changes nothing
- another writer's post returns 404 for reading, saving and deleting, is not in the list, and still exists afterwards
- deleting removes the post, also when its version has moved on; deleting it again, or saving it, returns 404
- a save or delete without a CSRF token is refused
- a signed-out htmx save returns 401, and a signed-out page request still redirects to sign-in
- a body containing `</textarea><script>` comes back escaped
- a 404 page request shows the app's own error page
- the list is ordered, paged and handles having no posts and a page number past the end

Manual checks with the `local` profile:
1. Type, wait for "Saved", reload: the text is there.
2. With the browser's network throttled, keep typing while a save is running: no conflict appears.
3. Open one post in two tabs and edit both: the second shows the conflict and keeps its text.
4. Delete the session cookie and type: "Not saved" appears and the text stays.
5. Type and delete straight away: only the delete question appears, and the post is gone from the list.
6. Run `emil:break-ui` on the list and the editor, and fix what it reports as broken.
