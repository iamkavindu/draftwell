"""Adds sample posts to a local writer account, through the running app."""

import argparse
import sys
from collections import Counter

import httpx

import manifest
from client import USERS, Draftwell, DraftwellError
from content import SamplePost, State, edge_cases, sample_posts


def add(app: Draftwell, post: SamplePost) -> None:
    post_id = app.create()
    # Recorded before anything else can fail, so clean.py can always find it.
    manifest.add(app.user, post_id)

    text = {"title": post.title, "markdown": post.markdown, "tags": post.tags, "excerpt": post.excerpt}
    app.save(post_id, **text)
    if post.state is State.DRAFT:
        return
    app.publish(post_id)
    if post.state is State.CHANGED:
        text["markdown"] += "\n\n## Update\n\nThis part was written after publishing, so readers do not see it yet."
        app.save(post_id, **text)
    elif post.state is State.UNPUBLISHED:
        app.unpublish(post_id)


def count(text: str) -> int:
    number = int(text)
    if number < 0:
        raise argparse.ArgumentTypeError("must be 0 or more")
    return number


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--user", choices=USERS, default=USERS[0], help="whose posts to add (default: %(default)s)")
    parser.add_argument("--count", type=count, default=20, help="how many posts to add (default: %(default)s)")
    parser.add_argument("--seed", type=int, default=1, help="another number makes other posts (default: %(default)s)")
    parser.add_argument("--edge-cases", action="store_true", help="also add empty, very long and right-to-left posts")
    args = parser.parse_args()

    posts = sample_posts(args.count, args.seed) + (edge_cases() if args.edge_cases else [])
    try:
        with Draftwell(args.user) as app:
            for post in posts:
                add(app, post)
    except (DraftwellError, httpx.HTTPError) as e:
        sys.exit(f"{e}\nPosts made before this error are recorded. Remove them with: uv run clean.py")

    print(f"Added {len(posts)} posts for {args.user}:")
    for state, number in Counter(post.state for post in posts).most_common():
        print(f"  {number:>3} {state}")


if __name__ == "__main__":
    main()
