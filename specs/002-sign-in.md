# Spec 002: Sign-in and site creation

## Goal
An allowlisted writer signs in and sees their site key. Production uses GitHub; local development uses Keycloak. The same code handles both.

## Before starting (human)
Nothing for local development. For the GitHub check at the end:
- Register a GitHub OAuth app with callback `http://localhost:8080/login/oauth2/code/github`. Production later needs its own app with the real domain.
- Export `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` and `DRAFTWELL_ALLOWED_GITHUB_IDS`.
- Your numeric ID is the `id` field at `https://api.github.com/users/<username>`.

## Behaviour
- The `local` profile offers only Keycloak and the `prod` profile only GitHub. With neither, the app fails to start.
- GitHub settings come from environment variables. Nothing secret is committed, except the throwaway Keycloak credentials.
- Only subjects listed for that provider in `draftwell.auth.allowed-subjects.<provider>` may sign in. An empty or missing list allows nobody.
- A rejected account gets no session and no database row, and sees a short message.
- First sign-in creates the user and one site. Later sign-ins create neither.
- A user is identified by provider and subject, never by email or username. Email may be null.
- The site key is at least 128 bits from `SecureRandom`, URL-safe.
- Signed-in home page shows the site key and a sign-out button.
- Sign-out is a POST with CSRF protection. It ends the Draftwell session, not the one at GitHub or Keycloak.
- Public without sign-in: the sign-in page, static assets, `/webjars/**`, `/actuator/health`. Everything else requires sign-in.
- The sign-in page shows a button for each registered provider, with no provider name hardcoded.

## Local Keycloak
- `compose.yaml` gets a `keycloak` service:
  - image `quay.io/keycloak/keycloak:26.8.4`, command `start-dev --import-realm`
  - port `127.0.0.1:8081:8080`
  - `KC_BOOTSTRAP_ADMIN_USERNAME` and `KC_BOOTSTRAP_ADMIN_PASSWORD`, both `admin`
  - `./keycloak` mounted read-only at `/opt/keycloak/data/import`
  - no data volume
- `keycloak/draftwell-realm.json` is provided. It defines the realm, the client and three users whose passwords equal their usernames: `writer1` and `writer2` (allowed) and `outsider` (not allowed). Their IDs are fixed so the allowlist can be committed.
- Keycloak skips the import if the realm exists. After editing the file, run `docker compose rm -sf keycloak`, then `docker compose up -d keycloak`. Wait until it is up before starting the app.

## Design
- Code lives in `identity`; security configuration and persistence in `identity.internal`.
- Other modules get the current user and site through `identity`'s public API, which does not expose provider types.
- Keycloak sign-in never reaches a custom `OAuth2UserService`. Configure both `userService` (delegating to `DefaultOAuth2UserService`) and `oidcUserService` (delegating to `OidcUserService`). Both call one shared component that checks the allowlist, then creates the user and site if needed.
- The provider is the client registration ID. The subject is the principal's `getName()`: GitHub's numeric `id` or Keycloak's `sub`.
- `application-local.properties`:
  ```properties
  spring.security.oauth2.client.registration.keycloak.client-name=Keycloak
  spring.security.oauth2.client.registration.keycloak.client-id=draftwell
  spring.security.oauth2.client.registration.keycloak.client-secret=local-only-secret
  spring.security.oauth2.client.registration.keycloak.scope=openid,profile,email
  spring.security.oauth2.client.provider.keycloak.issuer-uri=http://localhost:8081/realms/draftwell
  draftwell.auth.allowed-subjects.keycloak=11111111-1111-1111-1111-111111111111,22222222-2222-2222-2222-222222222222
  ```
- `application-prod.properties`:
  ```properties
  spring.security.oauth2.client.registration.github.client-id=${GITHUB_CLIENT_ID}
  spring.security.oauth2.client.registration.github.client-secret=${GITHUB_CLIENT_SECRET}
  draftwell.auth.allowed-subjects.github=${DRAFTWELL_ALLOWED_GITHUB_IDS:}
  ```
- `issuer-uri` is read at startup, so Keycloak must be up before the app is.
- `V1__identity.sql`:
  - `app_user(id uuid pk, provider text not null, subject text not null, email text, unique(provider, subject))`
  - `site(id uuid pk, owner_id uuid not null references app_user, site_key text not null unique)`
- Pages use Thymeleaf with the Shadleaf layout fragments.
- Tests use dummy settings for both providers in `src/test/resources/config/application.properties`. Give Keycloak explicit endpoint URIs there instead of `issuer-uri`, so tests need no running Keycloak.

## Out of scope
Google sign-in, Keycloak in production, linking one person's GitHub and Keycloak accounts, profiles, site key regeneration, posts, public API, htmx.

## Done when
`./mvnw clean verify` passes without a running Keycloak or real GitHub credentials, with tests for:
- anonymous request to `/` is redirected to sign-in
- for each provider: an allowed subject creates one user and one site, also after a second sign-in
- for each provider: a disallowed subject is rejected and creates nothing
- a subject allowed for one provider is rejected for the other
- each user sees only their own site key
- sign-out without a CSRF token is refused

The allowlist tests must go through the configured user services. MockMvc's `oauth2Login()` and `oidcLogin()` start already signed in, so they cannot show a rejection.

Manual checks:
1. `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`: `writer1` sees a site key, `writer2` a different one, `outsider` is rejected. Use a private window per user, because Keycloak remembers the last one.
2. `./mvnw spring-boot:run -Dspring-boot.run.profiles=prod` with the GitHub variables set: sign in and see the site key.
