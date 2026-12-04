"""Index the reviewed consumer rules in an assistant-owned SQLite database."""

import json
import re
import sqlite3
from contextlib import closing
from pathlib import Path

from pydantic import BaseModel

RULES = Path(__file__).with_name("rules.json")


class Source(BaseModel):
    title: str
    reference: str
    excerpt: str


def tokens(text: str) -> list[str]:
    # SQLite's default tokenizer treats a run of Chinese characters as one word.
    terms = []
    for part in re.findall(r"[\u3400-\u9fff]+|[a-z0-9_]+", text.lower()):
        if part.isascii():
            terms.append(part)
        else:
            terms.extend(part[i : i + 2] for i in range(len(part) - 1))
    return list(dict.fromkeys(terms))


def build_index(path: Path) -> None:
    rules = json.loads(RULES.read_text(encoding="utf-8"))
    path.parent.mkdir(parents=True, exist_ok=True)
    with closing(sqlite3.connect(path)) as db, db:
        db.execute("BEGIN IMMEDIATE")
        db.execute("""CREATE VIRTUAL TABLE IF NOT EXISTS rule_index USING fts5(
            topics, title UNINDEXED, reference UNINDEXED, excerpt UNINDEXED
        )""")
        db.execute("DELETE FROM rule_index")
        db.executemany(
            "INSERT INTO rule_index VALUES (?, ?, ?, ?)",
            [
                (
                    " ".join(tokens(rule["title"] + " " + rule["keywords"])),
                    rule["title"],
                    rule["reference"],
                    rule["excerpt"],
                )
                for rule in rules
            ],
        )


def retrieve(path: Path, question: str) -> list[Source]:
    terms = tokens(question)
    if not terms:
        return []
    # Only tokenizer-produced terms enter the FTS expression.
    # Require a topic match so filler in the prose does not trigger generation.
    query = "topics : (" + " OR ".join(f'"{term}"' for term in terms) + ")"
    with closing(sqlite3.connect(path.as_uri() + "?mode=ro", uri=True)) as db:
        rows = db.execute(
            """
            SELECT title, reference, excerpt FROM rule_index
            WHERE rule_index MATCH ? ORDER BY bm25(rule_index), rowid LIMIT 3
        """,
            (query,),
        ).fetchall()
    return [
        Source(title=title, reference=ref, excerpt=excerpt)
        for title, ref, excerpt in rows
    ]
