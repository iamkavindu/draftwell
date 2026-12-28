# Draftwell: Design

Applies to every page of the writer UI. Specs say what a page does; this says how pages look and behave together. How to use the components is in `.claude/rules/shadleaf.md`.

## Character
A quiet writing tool. The writer's text is the most prominent thing on the screen, and controls stay plain. When in doubt, use the Shadleaf default.

## Look
- Skin: `vega`, Shadleaf's default. Change it only through `shadleaf.skin`.
- Colours, radius and fonts: Shadleaf's tokens, unchanged for now. A brand colour, when there is one, is set once by overriding `--primary` and `--primary-foreground` for light and dark.
- Never write a literal colour in a template or in our stylesheet.
- Light and dark both work, with a theme toggle in the header.
- Icons: Lucide through `<sl:icon>`. No emoji as icons.

## Layout
- Every signed-in page shares one shell: a header with the app name, the main links, the theme toggle and the user menu. Use the header layout in Shadleaf's `components/application-shell.md`.
- One column, centred. Lists up to 64rem wide, the editor and forms up to 48rem.
- One `h1` per page. The page's main action sits beside it.
- Works from 320px wide and at 200% zoom, with no sideways scrolling except wide tables and code in the preview.

## Behaviour
- One primary button per page. Destructive buttons use the `destructive` variant and never sit next to the primary one.
- Anything that cannot be undone asks first, in an `sl:alert-dialog` that names the item. The confirm button says what happens ("Delete post", not "OK").
- Field errors show next to the field. The editor instead names the field in its save status. What the user typed is never cleared.
- Save state appears in one fixed place, announced with `role="status"`. Failures use `role="alert"` and stay until resolved.
- Status is always shown as text, never by colour alone.
- Empty lists say what goes there and offer the action that fills them.
- Long titles wrap in the editor. In lists they are cut off with the full title available.
- Every action works by keyboard with a visible focus ring.
- No motion beyond what Shadleaf's components already have.

## Words
Plain, short, sentence case. Buttons name the action. Error messages say what happened and what to do next.

## Design skills
This file and `.claude/rules/shadleaf.md` win over any skill.

| Skill | Use |
|---|---|
| `ui-ux-pro-max` | Yes, for checks: search its `ux` domain for the pattern at hand, such as forms, dialogs or empty states. Not `--design-system`, `--persist` or its colours and fonts. |
| `emil:break-ui` | Yes, once a page works: use its list of worst-case data and its report. Put the data in through tests or local posts, not a toggle in the templates. For local posts, start with `uv run seed.py --edge-cases` in `data/` and add by hand what it lacks. |
| `taste-copywriting` (part of taste-skill) | Optional, for labels and messages. |
| `design-taste-frontend` (the main taste-skill) | No. It invents a new look for each page. |
| `hallmark` | No. It brings its own themes, tokens and stylesheet, and is built mainly for new websites. |
| Emil's other skills | No. They are mostly about animation, gestures, React and mobile apps. |

`design-taste-frontend` and `hallmark` suit a public landing page, if Draftwell gets one.
