"""SQLite storage for articles, grouped into collections.

A collection is one feed URL. The client takes at most 100 articles / 2 MiB per
feed, so a large library is split into collections and the reader picks one in
"我的 → 文章来源".
"""
import json
import sqlite3
import threading
import time

import schema


class Store:
    def __init__(self, path):
        self._lock = threading.Lock()
        self._db = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
        self._db.row_factory = sqlite3.Row
        self._db.execute("PRAGMA journal_mode=WAL")
        self._db.execute(
            """CREATE TABLE IF NOT EXISTS articles (
                id TEXT PRIMARY KEY,
                collection TEXT NOT NULL DEFAULT 'default',
                position INTEGER NOT NULL,
                published INTEGER NOT NULL DEFAULT 0,
                data TEXT NOT NULL,
                created REAL NOT NULL,
                updated REAL NOT NULL)"""
        )
        self._db.execute(
            "CREATE INDEX IF NOT EXISTS feed ON articles(collection, published, position)"
        )

    def close(self):
        self._db.close()

    # -- reads ---------------------------------------------------------------

    def summaries(self, collection=None, query=""):
        sql = "SELECT id, collection, position, published, data, updated FROM articles"
        where, args = [], []
        if collection:
            where.append("collection = ?")
            args.append(collection)
        if query:
            where.append("(id LIKE ? OR data LIKE ?)")
            like = "%" + query.replace("%", "").replace("_", "") + "%"
            args += [like, like]
        if where:
            sql += " WHERE " + " AND ".join(where)
        sql += " ORDER BY collection, position, id"
        with self._lock:
            rows = self._db.execute(sql, args).fetchall()
        out = []
        for row in rows:
            data = json.loads(row["data"])
            out.append(
                {
                    "id": row["id"],
                    "collection": row["collection"],
                    "position": row["position"],
                    "published": bool(row["published"]),
                    "title": data["title"],
                    "level": data["level"],
                    "topic": data["topic"],
                    "paragraphs": len(data["paragraphs"]),
                    "quiz": len(data["quiz"]),
                    "updated": row["updated"],
                }
            )
        return out

    def get(self, article_id):
        with self._lock:
            row = self._db.execute("SELECT * FROM articles WHERE id = ?", (article_id,)).fetchone()
        if row is None:
            return None
        return {
            "article": json.loads(row["data"]),
            "collection": row["collection"],
            "published": bool(row["published"]),
            "position": row["position"],
        }

    def collections(self):
        with self._lock:
            rows = self._db.execute(
                "SELECT collection, COUNT(*) AS total, SUM(published) AS live "
                "FROM articles GROUP BY collection ORDER BY collection"
            ).fetchall()
        return [{"name": r["collection"], "total": r["total"], "published": r["live"] or 0} for r in rows]

    def published(self, collection):
        with self._lock:
            rows = self._db.execute(
                "SELECT data FROM articles WHERE collection = ? AND published = 1 "
                "ORDER BY position, id",
                (collection,),
            ).fetchall()
        return [json.loads(r["data"]) for r in rows]

    def feed(self, collection):
        """(kept, skipped_ids, body) for one collection, within client limits."""
        return schema.fit_feed(self.published(collection))

    def export(self, collection=None):
        sql = "SELECT data FROM articles"
        args = []
        if collection:
            sql += " WHERE collection = ?"
            args.append(collection)
        sql += " ORDER BY collection, position, id"
        with self._lock:
            rows = self._db.execute(sql, args).fetchall()
        return [json.loads(r["data"]) for r in rows]

    # -- writes --------------------------------------------------------------

    def _next_position(self, collection):
        row = self._db.execute(
            "SELECT COALESCE(MAX(position), 0) + 1 AS n FROM articles WHERE collection = ?",
            (collection,),
        ).fetchone()
        return row["n"]

    def _upsert(self, article, collection, published):
        """Insert or replace. Keeps position and publish state of existing rows
        unless a new collection/state is given. Returns "added" or "replaced"."""
        now = time.time()
        data = json.dumps(article, ensure_ascii=False)
        row = self._db.execute(
            "SELECT collection, published FROM articles WHERE id = ?", (article["id"],)
        ).fetchone()
        if row is None:
            self._db.execute(
                "INSERT INTO articles(id, collection, position, published, data, created, updated) "
                "VALUES (?,?,?,?,?,?,?)",
                (
                    article["id"],
                    collection or "default",
                    self._next_position(collection or "default"),
                    1 if published else 0,
                    data,
                    now,
                    now,
                ),
            )
            return "added"
        target = collection or row["collection"]
        position_sql = ""
        args = [data, now, target, row["published"] if published is None else int(published)]
        if target != row["collection"]:
            position_sql = ", position = ?"
            args.append(self._next_position(target))
        args.append(article["id"])
        self._db.execute(
            "UPDATE articles SET data = ?, updated = ?, collection = ?, published = ?"
            + position_sql
            + " WHERE id = ?",
            args,
        )
        return "replaced"

    def put(self, article, collection=None, published=None):
        """Validate then store one article. `published=None` keeps current state
        (new articles start as drafts)."""
        article = schema.validate_article(article)
        if collection is not None:
            _check_collection(collection)
        with self._lock:
            self._db.execute("BEGIN")
            try:
                result = self._upsert(article, collection, published)
                self._db.execute("COMMIT")
            except BaseException:
                self._db.execute("ROLLBACK")
                raise
        return article, result

    def import_many(self, items, collection="default", publish=False, replace=False):
        """Import a list, validating each item independently.

        Returns {"added", "replaced", "skipped", "errors": [{index, id, error}]}.
        Valid items are kept even if others fail, so a big library can be
        imported in one pass and the error report fixed afterwards.
        """
        _check_collection(collection)
        report = {"added": 0, "replaced": 0, "skipped": 0, "errors": []}
        with self._lock:
            self._db.execute("BEGIN")
            try:
                for index, item in enumerate(items):
                    try:
                        article = schema.validate_article(item)
                    except schema.ValidationError as e:
                        raw_id = item.get("id") if isinstance(item, dict) else None
                        report["errors"].append(
                            {"index": index, "id": raw_id if isinstance(raw_id, str) else None, "error": str(e)}
                        )
                        continue
                    exists = self._db.execute(
                        "SELECT 1 FROM articles WHERE id = ?", (article["id"],)
                    ).fetchone()
                    if exists and not replace:
                        report["skipped"] += 1
                        continue
                    result = self._upsert(article, collection, True if publish else None)
                    report[result] += 1
                self._db.execute("COMMIT")
            except BaseException:
                self._db.execute("ROLLBACK")
                raise
        return report

    def set_published(self, article_id, published):
        with self._lock:
            cur = self._db.execute(
                "UPDATE articles SET published = ?, updated = ? WHERE id = ?",
                (int(published), time.time(), article_id),
            )
        return cur.rowcount == 1

    def set_collection(self, article_id, collection):
        _check_collection(collection)
        with self._lock:
            row = self._db.execute("SELECT collection FROM articles WHERE id = ?", (article_id,)).fetchone()
            if row is None:
                return False
            if row["collection"] != collection:
                self._db.execute(
                    "UPDATE articles SET collection = ?, position = ?, updated = ? WHERE id = ?",
                    (collection, self._next_position(collection), time.time(), article_id),
                )
        return True

    def delete(self, article_id):
        with self._lock:
            cur = self._db.execute("DELETE FROM articles WHERE id = ?", (article_id,))
        return cur.rowcount == 1

    def reorder(self, collection, ids):
        """Put `ids` first, in the given order; the rest keep their order after."""
        _check_collection(collection)
        with self._lock:
            current = [
                r["id"]
                for r in self._db.execute(
                    "SELECT id FROM articles WHERE collection = ? ORDER BY position, id", (collection,)
                )
            ]
            known = set(current)
            if len(set(ids)) != len(ids) or any(i not in known for i in ids):
                raise schema.ValidationError("ids must be unique articles of this collection")
            ordered = list(ids) + [i for i in current if i not in set(ids)]
            self._db.execute("BEGIN")
            try:
                for pos, article_id in enumerate(ordered, 1):
                    self._db.execute("UPDATE articles SET position = ? WHERE id = ?", (pos, article_id))
                self._db.execute("COMMIT")
            except BaseException:
                self._db.execute("ROLLBACK")
                raise


def _check_collection(name):
    if not isinstance(name, str) or not schema.COLLECTION_RE.fullmatch(name):
        raise schema.ValidationError("collection must be 1-32 of a-z 0-9 _ - (starting with a letter or digit)")
