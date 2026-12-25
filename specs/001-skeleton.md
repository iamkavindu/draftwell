# Spec 001: Skeleton and module boundaries

## Goal
Turn the generated project into the structure later specs build on.

## Current state
`./mvnw clean verify` passes with one context test on Java 25, Spring Boot 4.1.4 and PostgreSQL 18. The application starts.

## Changes
1. Add packages `identity`, `content`, `media` and `delivery`, each with a `package-info.java` stating what it owns.
2. Add `ArchitectureTests` using plain JUnit and ArchUnit's `ClassFileImporter`, excluding test classes:
   - module dependencies match the table in `docs/ARCHITECTURE.md`
   - no module uses another module's `internal` package
   - no cycles between modules
   Modules have no classes yet, so each rule needs `allowEmptyShould(true)`.
3. Confirm `application.properties` has `spring.jpa.open-in-view=false` and `spring.jpa.hibernate.ddl-auto=validate`.
4. Confirm `compose.yaml` and `TestcontainersConfiguration` use `postgres:18-alpine`.
5. Add `CLAUDE.local.md` and `.env` to `.gitignore`.

## Out of scope
Security configuration, entities, migrations, UI, new dependencies.

## Done when
- `./mvnw clean verify` passes.
- A temporary import from `identity` into another module's class makes `ArchitectureTests` fail. Remove it afterwards and show both outputs.
