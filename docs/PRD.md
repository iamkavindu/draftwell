# Draftwell: Product Requirements

## Problem
Publishing to a portfolio or blog site should not require writing posts inside that site's codebase. Draftwell manages the content; the consuming site renders and styles it.

## Users
- **Writer:** the owner at first, other writers later.
- **Consumer:** an external site that reads published posts.

## Requirements

### Sign-in
- Production uses GitHub sign-in. Local development uses Keycloak, so no GitHub account or internet connection is needed to sign in.
- Both behave the same for the writer. Only allowlisted accounts at first. Draftwell stores no passwords.
- A writer sees and changes only their own content.

### Writing
- A new post is always a draft.
- Markdown editor with manual save and autosave.
- Preview, publish, republish and unpublish. Publishing happens from the preview.
- Delete a post, after confirming. It cannot be undone, and a published post disappears from the public API at once.
- Autosave never changes what readers see.
- The slug is fixed after first publish.
- Tags, and an optional excerpt (generated if blank).
- Editor limits and the autosave interval are set in `specs/003-drafts.md`.

### Public API
- Each site (a writer's collection of posts in Draftwell) has a public site key used in the URL. It is not a secret.
- List published post metadata, paged.
- Fetch one post by slug as sanitized HTML.
- A wrong key, draft or unpublished post all return the same 404.
- The consuming site may call it from the browser, its server or its build.
- The contract is an OpenAPI document, `specs/005-public-api.openapi.yaml`.

### Images
- Upload from the editor and reference in Markdown.
- Served through a CDN.
- JPEG and PNG only. Limits are set in `specs/006-images.md`. Metadata is stripped.

## Not in scope for now
- Google sign-in, Keycloak in production, writer profiles
- Rendering or theming the consumer's site
- Comments, analytics, scheduled publishing
- Open registration
- Site key regeneration
- In the public API: filtering by tag, and posts as raw Markdown. Both can be added later without breaking the contract.

## Delivery order
1. Skeleton and module boundaries
2. Sign-in (GitHub and local Keycloak) and site creation
3. Drafts (spec 003), then publishing (spec 004)
4. Public API
5. Images (spec 006)
6. First release: the steps below

Milestones 1 to 5 (specs 001 to 006) are built. Next: the release.

## Done for the first release
The owner can sign in, write, publish, and see the post on their portfolio site through the API. Milestones 1 to 5 and the steps below cover this.

Before release: choose hosting, set up Cloudflare R2 with its domain, register the GitHub OAuth app and check a real sign-in over HTTPS, set up automatic database backups, and test one restore. Then check that the real portfolio lists the posts and shows one from the deployed API.

## Open questions
- Hosting provider
- A domain for images: Cloudflare R2 needs one on Cloudflare for its CDN
