# Spec 005: Public API

## Goal
Any site can read a writer's published posts with two requests: one lists the posts' metadata, the other loads one post's content. There is no sign-in and no secret. The site key in the URL is the only thing that says whose posts they are.

The contract is [`005-public-api.openapi.yaml`](005-public-api.openapi.yaml): paths, parameters, fields and status codes. Change it there first. This file holds what a contract cannot say.

## Standards

| For | Standard |
|---|---|
| API description | OpenAPI 3.1 |
| Errors | Problem details, RFC 9457 (`application/problem+json`) |
| Caching | ETag and `If-None-Match`, RFC 9110; `Cache-Control`, RFC 9111 |
| Dates | RFC 3339, in UTC |
| Calls from a browser | CORS, as in the Fetch standard |
| Paging | Spring Data's `PagedModel`. There is no common standard for a page's JSON |

## Defaults
Chosen for this spec. Change them here and in the contract before building.

| What | Default |
|---|---|
| Page size | 20, fixed |
| Order | first publish date, newest first, then post ID |
| Content format | JSON with HTML, whatever the `Accept` header says |
| Calls from a browser | allowed from every origin, without cookies |
| Rate limiting | none |

## Behaviour

### Access
- `GET /api/v1/**` needs no sign-in, starts no session and ignores cookies. Nothing else becomes public.
- The site key identifies a site. It protects nothing: whoever has it can read every published post on that site, and only those.
- The consuming site may call from the browser, from its server or while it is being built. A site that fetches at build time shows changes, also a takedown, only after its next build.

### List
- Metadata only, never the content.
- A site without published posts and a page past the end give 200 with an empty `content`.

### Post
- HTML is sanitized and safe to insert. Everything else is not HTML: `title`, `excerpt` and `tags` are plain text to escape.

### Errors
- An unknown site key, an unknown slug, a draft and an unpublished post all give 404 with the same status, title and detail. Only `instance`, the requested path, may differ.
- `page` is a whole number from 0 to 1,000,000. Anything else gives 400.
- Errors on the two endpoints, also unexpected ones, are problem details without technical details. The writer's pages keep their HTML error page.

### Caching
- Successful answers have an ETag and `Cache-Control: public, no-cache`. A matching `If-None-Match` gives 304.
- An unpublished or deleted post is gone from the API from the next request on.

## Design
- Code lives in `delivery.internal`. Add a site-key lookup to `IdentityApi`, and one public interface with its records to `content`. Both return an empty `Optional` or page when nothing is found, and expose no entities.
- Post data comes from `published_post` only, always by site ID. The list query does not load `html` or `markdown`.
- A separate security filter chain for `/api/v1/**`, ahead of the existing one: stateless, `GET`, `HEAD` and CORS preflight permitted, everything else denied. Configure CORS inside this chain, so it cannot reach the writer's pages.
- Problem details come from an exception handler limited to the API controller. Do not set `spring.mvc.problemdetails.enabled`: it is global and would change the writer's error pages.
- ETags come from Spring's `ShallowEtagHeaderFilter`, registered for `/api/v1/*` only. Set `Cache-Control` in the controller; otherwise Spring Security adds `no-store`.
- springdoc generates its description from the code, limited to `/api/v1/**`. A test compares it with the contract, so the two cannot drift apart. The description and the Swagger UI page stay behind sign-in.

## Out of scope
Filtering by tag and raw Markdown (both deferred, neither would break the contract), writing through the API, search, images, rate limiting, site key regeneration, longer cache lifetimes.

## Done when
`./mvnw clean verify` passes with tests for:
- the generated description has the contract's paths, parameters, status codes and fields
- both endpoints answer without a session and set no cookie; a POST is refused
- the list has metadata but no content, and is ordered and paged
- a saved but unpublished edit does not show; publishing it does
- an unknown key, unknown slug, draft and unpublished post give the same 404, apart from `instance`
- one site's key never returns another site's post, also when both use the same slug
- a post is gone after unpublishing and after deleting
- 400 for a page that is negative, too large or not a number
- errors are `application/problem+json`, also for a request with `Accept: text/html`
- a repeated request with the ETag gives 304, and 200 after publishing changes
- a request from another origin is allowed for the API and not for the writer's pages
- the writer's pages still require sign-in and keep their HTML error page

Manual check: with the `local` profile, publish a post, copy the site key from the home page, and load the list and the post with `fetch` from a page on another origin.

The check on the real portfolio site needs a deployed Draftwell and belongs to the release (`docs/PRD.md`).
