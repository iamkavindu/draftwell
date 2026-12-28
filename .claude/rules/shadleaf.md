---
paths:
  - "src/main/resources/templates/**/*.html"
  - "src/main/resources/static/**/*.css"
  - "src/main/resources/static/**/*.js"
---

# Shadleaf (`sl:` components)

Shadleaf is a server-rendered Thymeleaf component library that looks like shadcn/ui. It is not React: no JSX, Radix, `asChild` or shadcn part names.

## Look it up first
Use the docs for the version in `pom.xml` (currently 1.2.2), not `/current/`. If the version changes, change these paths too.
- Index: `https://shadleaf.dev/1.2.2/llms.txt`
- One component: `https://shadleaf.dev/1.2.2/components/<name>.md`
- One guide: `https://shadleaf.dev/1.2.2/guides/<name>.md`

Read a component's page before using it for the first time in a session. Fetch single pages, not `llms-full.txt`. For the exact props, or when offline, read the component's own template:

```bash
unzip -p ~/.m2/repository/io/github/wimdeblauwe/shadleaf-spring-boot-starter/1.2.2/shadleaf-spring-boot-starter-1.2.2.jar templates/sl/components/button.html
```

## Props and styling
- Use only documented props. An unknown attribute passes through to the HTML silently and does nothing.
- Set a prop from an expression with `th:`, such as `th:variant="${...}"`.
- Tailwind utility classes do nothing here (`shadleaf.assets.variant` is `standalone`). Change looks with props, then design tokens such as `--primary`, then our own stylesheet.
- Our stylesheet loads after the `sl/layout :: assets` fragment.

## Components
- Link that looks like a button: `<sl:button as="a" th:href="@{/x}">`.
- `<sl:button>` defaults to `type="button"`. Write `type="submit"` on the one that submits.
- Icon-only buttons need an `aria-label`, or rendering fails. Icons are `<sl:icon name="...">` with Lucide names.
- Forms: `th:object` on the form, `th:field` on `<sl:field>` (not on the control inside it), `<sl:form-errors/>` before the fields.
- Dialogs and sheets: give them an `id`, open with `commandfor="<id>" command="show-modal"`, close with `command="close"`.
- Signed-in user: `#slUser`. Sign-out is a POST form with `th:action`, which adds the CSRF token.

## Scripts
- Shadleaf loads Alpine.js itself (`shadleaf.assets.alpine` is `bundled`). Never add another Alpine script.
- Register our own `Alpine.data` on `alpine:init`, in a script before the `assets` fragment.

## htmx 4 (only when a spec uses htmx)
- Read `guides/htmx.md` first, and `guides/forms-htmx.md` for forms.
- Load `htmx.min.js`, then `ext/hx-alpine-compat.min.js`, both with `defer`, before the `assets` fragment.
- Inherited attributes need `:inherited`, such as `hx-boost:inherited="true"`.
- With a boosted body, `HX-Request` alone does not mean "return a fragment". Use the check in `components/application-shell.md`.

## Before finishing
Render every page you changed, through a test or in the browser. Wrong prop values and missing required props fail at render time, not at compile time.
