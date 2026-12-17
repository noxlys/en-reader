"""Article validation that mirrors app/src/main/java/org/greenleaf/reader/Feed.java.

Anything accepted here must also be accepted by the Android client, otherwise a
sync would fail and the client would keep its old list. Keep the two in step.
"""
import json
import re

MAX_FIELD = 3000          # Feed.field: raw length limit for every text field
MAX_FEED_BYTES = 2097152  # Feed.read: 2 MiB per response
MAX_FEED_ARTICLES = 100
MAX_PARAGRAPHS = 50
MAX_QUIZ = 20

ID_RE = re.compile(r"[A-Za-z0-9_-]{1,64}")
COLLECTION_RE = re.compile(r"[a-z0-9][a-z0-9_-]{0,31}")

ARTICLE_TEXT = ("title", "subtitle", "level", "topic", "cover", "intro")
PASSAGE_TEXT = ("en", "zh", "word", "ipa", "meaning", "note", "example")


class ValidationError(ValueError):
    pass


def _field(obj, key, where):
    if not isinstance(obj, dict) or key not in obj:
        raise ValidationError(f"{where}: missing {key}")
    value = obj[key]
    if not isinstance(value, str) or not value.strip() or len(value) > MAX_FIELD:
        raise ValidationError(f"{where}: invalid {key}")
    return value.strip()


def _passage(obj, where):
    p = {key: _field(obj, key, where) for key in PASSAGE_TEXT}
    if p["word"] not in p["en"]:
        raise ValidationError(f"{where}: word {p['word']!r} is not found in en")
    return p


def _quiz(obj, where):
    if not isinstance(obj, dict) or not isinstance(obj.get("options"), list):
        raise ValidationError(f"{where}: invalid options")
    options = obj["options"]
    for opt in options:
        if not isinstance(opt, str) or not opt.strip():
            raise ValidationError(f"{where}: invalid option")
    answer = obj.get("answer")
    # bool is an int subclass in Python; the client rejects non-integers.
    if (
        not isinstance(answer, int)
        or isinstance(answer, bool)
        or not 2 <= len(options) <= 6
        or not 0 <= answer < len(options)
    ):
        raise ValidationError(f"{where}: invalid quiz answer or option count")
    return {
        "question": _field(obj, "question", where),
        "options": list(options),
        "answer": answer,
        "why": _field(obj, "why", where),
    }


def validate_article(obj):
    """Return a normalised copy (known keys only, text trimmed) or raise."""
    if not isinstance(obj, dict):
        raise ValidationError("article must be an object")
    article_id = _field(obj, "id", "article")
    if not ID_RE.fullmatch(article_id):
        raise ValidationError("id must be 1-64 of A-Z a-z 0-9 _ -")
    out = {"id": article_id}
    for key in ARTICLE_TEXT:
        out[key] = _field(obj, key, article_id)
    paragraphs = obj.get("paragraphs")
    quiz = obj.get("quiz")
    if not isinstance(paragraphs, list) or not isinstance(quiz, list):
        raise ValidationError(f"{article_id}: paragraphs and quiz must be arrays")
    if not 1 <= len(paragraphs) <= MAX_PARAGRAPHS or not 1 <= len(quiz) <= MAX_QUIZ:
        raise ValidationError(f"{article_id}: invalid article size")
    out["paragraphs"] = [
        _passage(p, f"{article_id} paragraph {i + 1}") for i, p in enumerate(paragraphs)
    ]
    out["quiz"] = [_quiz(q, f"{article_id} quiz {i + 1}") for i, q in enumerate(quiz)]
    return out


def encode_feed(articles):
    """Serialise already-validated articles exactly as served to the client."""
    return json.dumps(articles, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def fit_feed(articles):
    """Take articles in order while the client limits still hold.

    Returns (kept, skipped_ids, body). The client replaces its whole list with
    one response, so overflow must be dropped here rather than sent.
    """
    kept, skipped = [], []
    for article in articles:
        if len(kept) >= MAX_FEED_ARTICLES:
            skipped.append(article["id"])
            continue
        if len(encode_feed(kept + [article])) > MAX_FEED_BYTES:
            skipped.append(article["id"])
            continue
        kept.append(article)
    return kept, skipped, encode_feed(kept)
