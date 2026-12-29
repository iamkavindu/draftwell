# Spec 006: Images

## Goal
A writer adds a picture to a post without leaving the editor. Readers get it from a CDN, at a sensible size and without the photo's hidden data, such as where it was taken.

## Defaults
Chosen for this spec. Change them here before building.

| What | Default |
|---|---|
| Formats | JPEG and PNG |
| File size | up to 5 MB |
| Picture size | up to 25 megapixels, enough for a 24-megapixel phone photo |
| Stored width | at most 2000 pixels, never enlarged |
| JPEG quality | 0.85 |
| Address | a random UUID, open to anyone who has it, from the upload on |
| Unused images | kept |

## Behaviour

### Adding an image
- The editor gets an "Add image" button. Pasting an image into the body or dropping one on it does the same.
- After the upload, `![](media:<id>)` appears at the cursor. The cursor goes between the brackets, and the status line asks for a description. If the writer typed during the upload, the cursor stays with their text.
- Images added together appear in the order they were chosen, and the cursor goes to the first one. An image is never inserted into the description of another one.
- The insertion counts as an edit, so autosave picks it up. Undo removes it.
- Several files are uploaded one after another. Pasted content that also has text is pasted as text.
- While an upload runs, the status line says so, and leaving the page asks first.
- A failed upload leaves the text alone and says why: wrong format, too large, too many pixels, unreadable, signed out, page out of date, or storage not reachable.

### Checking and cleaning
- The format comes from the file's content. Its name and declared type are ignored.
- The width and height are read from the header and checked before the picture is decoded. A small file can otherwise expand to fill the memory.
- The picture is turned upright, shrunk if it is too wide, and written again in the same format. Only the pixels survive, so all metadata is gone. Colours with a profile are converted to sRGB first, so they look the same.
- A JPEG with colours for print (CMYK) is refused with that reason.
- An animated PNG keeps its first frame only.

### Preview and publishing
- Preview and publish replace `media:<id>` in images with the full address. Text in code blocks is not touched.
- Only the site's own images are replaced. An unknown ID and another writer's ID are treated the same.
- With an unknown ID, the preview says that an image is missing, and publishing is refused with an error on the body.
- Images on other sites, by `http` or `https`, keep working.
- The public API's contract does not change: `html` has full addresses.

### After a takedown
Unpublishing or deleting a post does not remove its images. Anyone who has an image's address can still open it.

## Design

### Module
- Code lives in `media.internal`. The module's public API is one interface, `MediaApi`, with one method: given a site ID and media IDs, it returns the address of each one that belongs to the site.
- `content` calls it from the Markdown renderer. Replace the destination on the parsed image nodes, before rendering. Never search the text. The sanitizer's rules stay as they are.
- Next free Flyway number:
  ```sql
  create table media (
    id           uuid primary key,
    site_id      uuid not null references site,
    content_type text not null check (content_type in ('image/jpeg', 'image/png')),
    created_at   timestamptz not null
  );
  create index on media (site_id);
  ```
- The object's key is `<id>.jpg` or `<id>.png`. The address is the public URL, a slash and the key.

### Upload
- `POST /media`, multipart with one `file`, for a signed-in writer and with the CSRF token in the `X-CSRF-TOKEN` header.
- 201 with `{"id": "<uuid>"}`. Errors are problem details (RFC 9457) whose `detail` is the message to show: 413 over 5 MB, 422 for a picture that is refused, 502 when storage fails. This is the editor's own endpoint, not part of the public API or its contract.
- Store the object first, then insert the row. If the insert fails, an unused file is left behind, but a row never points to nothing. No database transaction is open during the upload.
- Process one picture at a time. A 25-megapixel picture takes about 100 MB of memory.
- The app checks the 5 MB itself. Spring's own limit is higher, 10 MB, and only stops far larger files. Set `spring.servlet.multipart.resolve-lazily=true`, so the controller answers 413 for those too. The script checks the size first too, because the server may cut the connection on a much larger file.
- Thumbnailator enlarges a picture that is smaller than the target. Shrink only if the upright picture is wider than 2000 pixels, then turn it as a separate step: together with a forced size, its rotation is lost.
- Read the orientation from the file's EXIF segment. Java's metadata reader fails on photos that have it before the JFIF header.
- Java's PNG reader ignores colour profiles, and Java draws grey with transparency much too bright. Handle both before the picture is stored, and compare pixel values in tests.
- Java only warns about a JPEG that was cut off, and fills the rest with grey. Refuse the file on that warning.

### Editor script
- `fetch` with `redirect: 'manual'`, so a redirect to sign-in is recognised as signed out.
- The file input stays outside `#post-form`. Otherwise it would start an autosave and be sent with it.
- Handle every dropped file, also an unsupported one. By default the browser opens it in place of the page.

### Storage
One S3 client for both environments. Only settings differ, and no code branches on the profile.

| Setting | `local` | `prod` |
|---|---|---|
| `draftwell.media.endpoint` | `http://localhost:8333` | `${DRAFTWELL_MEDIA_ENDPOINT}` |
| `draftwell.media.bucket` | `draftwell-media` | `${DRAFTWELL_MEDIA_BUCKET}` |
| `draftwell.media.access-key` | committed, throwaway | `${DRAFTWELL_MEDIA_ACCESS_KEY}` |
| `draftwell.media.secret-key` | committed, throwaway | `${DRAFTWELL_MEDIA_SECRET_KEY}` |
| `draftwell.media.public-url` | `http://localhost:8333/draftwell-media` | `${DRAFTWELL_MEDIA_PUBLIC_URL}` |

- With a setting missing, the app fails to start.
- Client: region `auto`, path-style access on, chunked encoding off. Cloudflare requires the last one: R2 otherwise refuses uploads with 403.
- Set a time limit on calls, so a storage outage does not hold up the writer.
- Each object gets its `Content-Type` and `Cache-Control: public, max-age=31536000, immutable`. An address never gets different content.
- **Local:** SeaweedFS in `compose.yaml`, image `chrislusf/seaweedfs:4.59`, command `server -dir=/data -s3 -s3.config=...`, on `127.0.0.1:8333`. Its configuration file is committed and has two identities: the app, and `anonymous` with `Read:draftwell-media` only. The bucket is created by the first upload.
- **Production:** Cloudflare R2, set up at release. The public URL needs a domain on Cloudflare: the free `r2.dev` address is rate-limited and not cached.
- Published HTML contains the full address. Choose the final public URL before publishing real posts. After a change, each published post with images must be unpublished and published again.

### Dependencies
- `software.amazon.awssdk:s3`, 2.61.7
- `net.coobird:thumbnailator`, 0.4.21, for turning and shrinking. Java can do neither well on its own: it ignores a photo's orientation.

### Checked before writing this
With these versions and client settings, against SeaweedFS in Docker: uploading, reading without credentials, the stored headers, refusing to list or write without credentials, creating the bucket on first upload, and keeping files after a restart. Thumbnailator turned a rotated JPEG upright and removed its metadata. R2 itself is not tested; its settings come from [Cloudflare's Java example](https://developers.cloudflare.com/r2/examples/aws/aws-sdk-java/).

## Documents to update with the build
- `docs/ARCHITECTURE.md`: `media` table, storage settings per profile, the `media:` line under Publishing
- `docs/PRD.md`: milestone 5 is built
- `CLAUDE.md`: SeaweedFS in the local reset, and `docker compose up -d` once when other services already run
- `specs/004-publishing.md`: the image rule in Defaults points here

## Out of scope
Image library, deleting images, cover images, several sizes and `srcset`, cropping, WebP, GIF and other formats, upload progress in percent, limits per writer, setting up R2.

## Done when
`./mvnw clean verify` passes with tests, using SeaweedFS through Testcontainers, for:
- a JPEG and a PNG are stored and can be read without credentials, with the right type and cache headers
- a rotated photo comes out upright and without metadata
- colours stay right: grey with transparency, and a PNG with a colour profile; a CMYK JPEG is refused
- a wide picture is shrunk to 2000 pixels, and a small one keeps its size
- refused, with nothing stored: SVG, GIF, text named `.png`, a cut-off file, a file over 5 MB, and a small file that declares more than 25 megapixels
- uploading signed out or without a CSRF token stores nothing
- a storage failure gives 502 and leaves no row
- preview and publish show the full address; `media:` inside code stays as typed
- an unknown ID and another site's ID look the same: a warning in the preview, and nothing is published
- a published post's `html` in the public API has the full address
- the module rules still hold

Manual check, with the `local` profile: add a phone photo by button, paste and drop; type during an upload; undo an insertion; upload while signed out and with SeaweedFS stopped; publish, and open the image from the API's HTML. Check the editor at 320px, by keyboard, and in light and dark.

The check against R2 belongs to the release (`docs/PRD.md`).
