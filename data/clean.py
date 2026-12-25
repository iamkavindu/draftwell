"""Deletes the posts that seed.py added, and no others."""

import argparse
import sys

import httpx

import manifest
from client import USERS, Draftwell, DraftwellError


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--user", choices=USERS, help="clean only this writer (default: all)")
    args = parser.parse_args()

    seeded = {user: ids for user, ids in manifest.load().items() if args.user in (None, user)}
    if not seeded:
        print("Nothing to clean.")
        return
    try:
        for user, ids in seeded.items():
            with Draftwell(user) as app:
                deleted = 0
                for post_id in ids:
                    deleted += app.delete(post_id)
                    manifest.remove(user, post_id)
            print(f"{user}: deleted {deleted} posts, {len(ids) - deleted} were already gone.")
    except (DraftwellError, httpx.HTTPError) as e:
        sys.exit(str(e))


if __name__ == "__main__":
    main()
