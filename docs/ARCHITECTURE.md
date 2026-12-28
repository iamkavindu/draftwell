# Draftwell: Architecture

## Shape
One deployable modular monolith. Server-rendered UI (Thymeleaf, Shadleaf, htmx), PostgreSQL, and later S3-compatible storage behind a CDN. No separate front end, and no Spring Modulith.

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
- `media`: owned by a site.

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
- Image references (`media:<id>`) become CDN URLs at publish time (milestone 5).

## Interfaces
- Writer UI: session authentication with CSRF protection.
- Public API: anonymous, read-only, no session, callable from any origin without credentials. Contract: `specs/005-public-api.openapi.yaml`.
- `GET /api/v1/sites/{siteKey}/posts`
- `GET /api/v1/sites/{siteKey}/posts/{slug}`

## Caching
API responses use an ETag and `Cache-Control: public, no-cache`. Add longer lifetimes only when measured load needs them.

## Testing
- ArchUnit for module rules.
- Testcontainers PostgreSQL for persistence.
- Sign-in rules are tested for both providers, without a running Keycloak or real GitHub credentials.
- Explicit tests that one writer cannot reach another's data.
