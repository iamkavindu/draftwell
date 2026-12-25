# Sample data

Adds sample posts to a local writer account and removes them again. For local use only.

Start the app with the `local` profile on port 8080, then run from this directory:

```
uv run seed.py                              # 20 posts for writer1
uv run seed.py --user writer2 --count 50
uv run seed.py --edge-cases                 # also empty, very long and right-to-left posts
uv run clean.py                             # delete everything seed.py added
```

- The scripts sign in through Keycloak and use the app's own forms, so the app does the validation, slugs and rendering.
- `clean.py` deletes only the posts listed in `.seeded.json`, including any you edited by hand since. Without that file it deletes nothing.
- Running `seed.py` again adds more posts. The same `--seed` makes the same text.
- All posts get the current time, because the app sets the dates.
