# Draftwell

Blog content management platform: writers draft in Markdown and publish; external sites read published posts through a public API.

## Commands
- Full check (needs Docker): `./mvnw clean verify`
- Fix formatting, which the full check enforces: `./mvnw spotless:apply`
- One test class: `./mvnw test -Dtest=ClassName`
- Run locally with Keycloak sign-in (starts `compose.yaml`): `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`
- Add sample posts to the running local app (needs `uv`): `cd data && uv run seed.py`, with `--edge-cases` for empty, very long and right-to-left posts
- Remove them again: `cd data && uv run clean.py`

## Where to look
- Product scope: `docs/PRD.md`
- Design and module rules: `docs/ARCHITECTURE.md`
- Look, layout and which design skills to use: `docs/DESIGN.md`. Read it before planning or creating a page.
- UI components (Shadleaf): `.claude/rules/shadleaf.md`. Read it before planning or creating a page.
- Sample data scripts and their options: `data/README.md`
- Feature specs: `specs/`. Read the relevant spec before writing code.

## Working rules
- Build one spec at a time. Ask before going beyond it.
- A task is done when `./mvnw clean verify` passes. Show the output.
- Fill the local database only through the app or `seed.py` in `data/`. Clean it with `clean.py`, by deleting posts in the app, or with the full reset under Gotchas. Never use SQL or one-off scripts. Clean up after a check. Automated tests create their own data and never use these scripts.
- If a change to the sign-in, editor, preview or publish forms breaks the scripts, update `data/client.py` with it.
- Check the current docs for the pinned version before using a library API.

## Versions
- Do not change versions unless asked.
- Boot-managed dependencies have no explicit version.
- htmx library, springdoc, Shadleaf: check their Spring Boot compatibility before an upgrade.

## Conventions
- Module boundaries are enforced by ArchUnit. Do not weaken a rule to make code pass.
- Schema changes go in new Flyway migrations. Never edit an applied one.
- Every query for writer data is scoped by the owning site. Test cross-user access.
- The public API reads published snapshots only.
- Prefer a published standard or the framework's own convention over a home-made format. An HTTP API starts with an OpenAPI contract next to its spec.
- Never commit secrets. The only exception is throwaway credentials for local use.
- Sign-in must work with both GitHub (`prod` profile) and Keycloak (`local` profile). Provider differences stay in configuration and `identity.internal`.

## Gotchas
- Shadleaf serves its CSS and JavaScript from `/shadleaf/**`. Permit that path explicitly in the security configuration, or the sign-in page is unstyled.
- Keycloak uses OpenID Connect and GitHub plain OAuth2, so Spring Security calls `OidcUserService` for one and `OAuth2UserService` for the other. A sign-in rule must be applied to both.
- Spring Boot 4 uses Jackson 3 (`tools.jackson`); annotations stay in `com.fasterxml.jackson.annotation`.
- Use `@MockitoBean`, not `@MockBean`.
- PostgreSQL 18 Docker volumes mount at `/var/lib/postgresql`.
- To empty the local database: stop the app, then `docker compose rm -sfv postgres && docker compose up -d postgres`. The second command is needed because Spring Boot starts no Compose service while another one, such as Keycloak, is running. Flyway rebuilds the schema when the app starts.
- To also remove the local images, do the same with `seaweedfs`. Emptying only the database leaves their files behind, which is harmless.
- If uploads fail locally after pulling a change to `compose.yaml`, run `docker compose up -d` once. Spring Boot does not start a new service while others are running.
