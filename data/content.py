"""Makes believable blog posts. The same seed always makes the same posts."""

import random
from dataclasses import dataclass
from enum import StrEnum
from itertools import cycle

from faker import Faker


class State(StrEnum):
    DRAFT = "draft"
    PUBLISHED = "published"
    CHANGED = "published, with newer changes"
    UNPUBLISHED = "unpublished"


@dataclass(frozen=True)
class SamplePost:
    title: str
    markdown: str
    tags: list[str]
    excerpt: str
    state: State


@dataclass(frozen=True)
class Topic:
    name: str
    tags: tuple[str, ...]
    tips: tuple[str, ...]
    language: str
    code: str


TOPICS = (
    Topic(
        "PostgreSQL indexes",
        ("postgresql", "databases", "performance"),
        (
            "Read the query plan before adding an index",
            "Put the equality columns first in a composite index",
            "Drop the indexes that nothing reads",
            "Measure write cost as well as read speed",
        ),
        "sql",
        "explain analyze\nselect id, title\nfrom post\nwhere site_id = $1\norder by updated_at desc\nlimit 20;",
    ),
    Topic(
        "Spring Boot testing",
        ("java", "spring", "testing"),
        (
            "Test against the database you run in production",
            "Start the smallest context that proves the point",
            "Name tests after behaviour, not methods",
            "Keep one full sign-in test and make the rest cheap",
        ),
        "java",
        "@Test\nvoid savesADraft() {\n    Post post = posts.create();\n\n"
        "    assertThat(post.getStatus()).isEqualTo(\"DRAFT\");\n}",
    ),
    Topic(
        "server-rendered HTML",
        ("html", "htmx", "web"),
        (
            "Start with a form that works without JavaScript",
            "Return the fragment that changed, not the whole page",
            "Let the browser handle history and focus",
            "Send real status codes, even for partial pages",
        ),
        "html",
        '<form method="post" action="/posts">\n  <button type="submit">New post</button>\n</form>',
    ),
    Topic(
        "technical writing",
        ("writing", "documentation"),
        (
            "Say what the reader will be able to do",
            "Cut the first paragraph and see if anyone misses it",
            "Show one complete example before the options",
            "Read the draft aloud",
        ),
        "markdown",
        "## What you need\n\n- An account\n- Ten minutes\n\n## Steps\n\n1. Create a post.",
    ),
    Topic(
        "small web services in Python",
        ("python", "web", "tooling"),
        (
            "Pin the dependencies from the first day",
            "Set a timeout on every outbound call",
            "Validate input at the edge",
            "Log the request id with every error",
        ),
        "python",
        "import httpx\n\nwith httpx.Client(timeout=5) as client:\n"
        '    response = client.get("https://example.com")\n    response.raise_for_status()',
    ),
    Topic(
        "code review",
        ("teamwork", "code review"),
        (
            "Keep each change small enough to read in one sitting",
            "Explain why in the description",
            "Mark which comments must be fixed",
            "Leave formatting to the tools",
        ),
        "text",
        "Why: two writers could claim the same slug.\nWhat: the database now rejects the second one.",
    ),
)

TITLES = (
    "A practical guide to {topic}",
    "What I got wrong about {topic}",
    "{topic}, one year later",
    "Habits that help with {topic}",
    "Notes on {topic}",
    "How {company} approaches {topic}",
    "{topic} for busy teams",
)

INTROS = (
    "Last month {name} asked me how we handle {topic}. The short answer fits in a sentence, but the "
    "reasons behind it took us most of a year to learn.",
    "Most advice about {topic} is written for much larger teams. This is what has worked for a team of {n}.",
    "We changed how we work on {topic} after a bad week in {month}. These are the notes I wish I had had then.",
)

REASONS = (
    "It sounds obvious, and we still skipped it for months. Once we stopped, the same problem came "
    "up about **{n} times less** in a quarter.",
    "{name} pointed this out in a review. It costs a few minutes and saves the *next* person an afternoon.",
    "This is the step people drop when they are in a hurry, which is exactly when it matters most.",
    "We tried the opposite first. It worked until the second person joined the project.",
    "There are exceptions, but we now write down why each time we make one.",
)

CLOSINGS = (
    "None of this is new. Pick the one that would have helped you last week and start there.",
    "If you do only one of these, do the first. The others get easier after it.",
    "I will update this post as we learn more. The [example project](https://example.com) has the details.",
)


def sample_posts(count: int, seed: int) -> list[SamplePost]:
    rng = random.Random(seed)
    fake = Faker("en_GB")
    fake.seed_instance(seed)
    # Every title and topic is used once before any pair comes back.
    pairs = [(title, topic) for title in TITLES for topic in TOPICS]
    rng.shuffle(pairs)
    return [_post(rng, fake, state, *pair) for state, pair in zip(_states(rng, count), cycle(pairs))]


def _states(rng: random.Random, count: int) -> list[State]:
    """Each state in turn first, so that even a small run shows them all, then mostly published."""
    states = list(State)[:count]
    states += rng.choices(list(State), weights=(25, 50, 15, 10), k=count - len(states))
    rng.shuffle(states)
    return states


def _post(rng: random.Random, fake: Faker, state: State, title: str, topic: Topic) -> SamplePost:

    def fill(text: str) -> str:
        return text.format(
            topic=topic.name,
            name=fake.first_name(),
            company=fake.company(),
            month=fake.month_name(),
            n=rng.randint(3, 9),
        )

    title = fill(title)
    title = title[0].upper() + title[1:]
    intro = fill(rng.choice(INTROS))
    tips = rng.sample(topic.tips, k=rng.randint(2, len(topic.tips)))
    parts = [intro]
    for tip, reason in zip(tips, rng.sample(REASONS, k=len(tips))):
        parts += [f"## {tip}", fill(reason)]
    parts.insert(3, f"```{topic.language}\n{topic.code}\n```")
    # Not every post has every element, so lists and previews look varied.
    if rng.random() < 0.4:
        parts.append(_table(rng))
    if rng.random() < 0.4:
        parts.append(f"> The best process is the one people still follow in {fake.month_name()}.\n>\n> {fake.name()}")
    if rng.random() < 0.3:
        parts.append(f"![A placeholder picture](https://picsum.photos/seed/{rng.randint(1, 999)}/800/400)")
    parts += ["## In short", "\n".join(f"- {tip}" for tip in tips), rng.choice(CLOSINGS)]

    return SamplePost(
        title=title,
        markdown="\n\n".join(parts),
        tags=rng.sample(topic.tags, k=rng.randint(1, len(topic.tags))),
        # Without an excerpt the app takes one from the text. Both cases should show up.
        excerpt=f"{len(tips)} things that helped us with {topic.name}." if rng.random() < 0.6 else "",
        state=state,
    )


def _table(rng: random.Random) -> str:
    before, after = rng.randint(40, 90), rng.randint(5, 35)
    return f"| Measure | Before | After |\n|:--|--:|--:|\n| Minutes per week | {before} | {after} |"


def edge_cases() -> list[SamplePost]:
    """Posts that test the limits of the layout and the rendering."""
    return [
        SamplePost("", "", [], "", State.DRAFT),
        SamplePost("Only a title", "", [], "", State.DRAFT),
        SamplePost(
            ("A very long title that keeps going " * 6)[:200].strip(),
            "The title is close to the limit of 200 characters.",
            [f"tag number {n}" for n in range(1, 11)],
            ("A long excerpt. " * 19)[:300].strip(),
            State.PUBLISHED,
        ),
        SamplePost(
            "ملاحظات حول الكتابة",
            "هذه تدوينة قصيرة مكتوبة من اليمين إلى اليسار.",
            ["العربية"],
            "",
            State.PUBLISHED,
        ),
        SamplePost(
            '<b>Bold</b> & "quoted"',
            "<script>alert('escaped')</script>\n\nThe tags above must show up as text.",
            ["html"],
            "",
            State.PUBLISHED,
        ),
    ]
