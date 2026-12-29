# Draftwell: Architecture

## Shape
One deployable modular monolith. Server-rendered UI (Thymeleaf, Shadleaf, htmx), PostgreSQL, and S3-compatible storage behind a CDN for images. No separate front end, and no Spring Modulith.

## Modules
Base package `dev.iamkavindu.draftwell`.

| Module | Owns | May depend on |
|---|---|---|
| `identity` | users, sign-in, sites, site keys | none |
| `media` | uploads, storage, image references | `identity` |
| `content` | drafts, rendering, sanitizing, publishing | `identity`, `media` |
| `delivery` | public read API | `identity`, `content` |

Each module's root package is its public API. `<module>.internal` is private to the module.

## Data model
- `app_user`: unique by provider and subject, never matched by email.
- `site`: owned by a user; has a unique site key. A user may own several; the app creates one.
- `post`: working copy. Status `DRAFT`, `PUBLISHED` or `UNPUBLISHED`. Optimistic locking.
- `published_post`: snapshot readers see, including rendered HTML.
- `media`: an uploaded image, owned by a site. The file is in the storage, named after its id.

Slugs are unique per site. Tags are `varchar(50)[]` with a GIN index on published posts, ready for filtering by tag. A tag query must use array containment (`@>`): `= any(tags)` can never use that index.

## Sign-in
| Profile | Provider | Protocol | Client settings |
|---|---|---|---|
| `local` | Keycloak from `compose.yaml` | OpenID Connect | committed, throwaway |
| `prod` | GitHub | OAuth2 | environment variables |

- Each profile registers only its own provider. With neither profile, no provider is registered and the app fails to start.
- Both providers go through one allowlist check and one first-sign-in step in `identity.internal`.
- Code outside `identity` never knows which provider was used, and no code branches on the active profile.
- `app_user.provider` is the client registration ID (`github` or `keycloak`). `subject` is GitHub's numeric ID or Keycloak's `sub`.

## Publishing
- Publish renders, sanitizes and upserts `published_post` in one transaction.
- Unpublish deletes the snapshot and sets the status. Deleting a post deletes its snapshot too.
- Preview and publish share one renderer. Raw HTML in Markdown is escaped, then the output is sanitized against an allowlist.
- Image references (`media:<id>`) become full URLs when a post is rendered, for the site's own images only. Published HTML keeps the URL it got, so after a change of `draftwell.media.public-url` each post with images must be unpublished and published again.

## Images
| Profile | Storage | Settings (`draftwell.media.*`) |
|---|---|---|
| `local` | SeaweedFS from `compose.yaml` | committed, throwaway |
| `prod` | Cloudflare R2 | environment variables, `DRAFTWELL_MEDIA_*` |

- One S3 client serves both. With a setting missing, the app fails to start.
- Uploads are checked, turned upright, shrunk and stripped of metadata before they are stored. Details: `specs/006-images.md`.
- An image can be loaded by anyone who has its URL, from the upload on, also after its post is unpublished.

## Interfaces
- Writer UI: session authentication with CSRF protection.
- Public API: anonymous, read-only, no session, callable from any origin without credentials. Contract: `specs/005-public-api.openapi.yaml`.
- `GET /api/v1/sites/{siteKey}/posts`
- `GET /api/v1/sites/{siteKey}/posts/{slug}`

## Caching
API responses use an ETag and `Cache-Control: public, no-cache`. Add longer lifetimes only when measured load needs them.

## Testing
- ArchUnit for module rules.
- Testcontainers PostgreSQL for persistence, and SeaweedFS for images.
- Sign-in rules are tested for both providers, without a running Keycloak or real GitHub credentials.
- Explicit tests that one writer cannot reach another's data.
