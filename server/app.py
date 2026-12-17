#!/usr/bin/env python3
"""Greenleaf back office: public article feed + token-protected admin API/UI.

Standard library only. Run `python3 server/app.py --help`.

The public feed is what the Android client fetches (README "文章接口"). The
client requires HTTPS, so put this behind a TLS reverse proxy in production and
keep the default 127.0.0.1 bind.
"""
import argparse
import hashlib
import hmac
import json
import os
import pathlib
import re
import secrets
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlsplit

import schema
from store import Store

HERE = pathlib.Path(__file__).resolve().parent
MAX_BODY = 16 * 1024 * 1024
SEGMENT = r"[A-Za-z0-9_-]{1,64}"


class Api:
    """Transport-independent request logic, so tests can call it directly."""

    def __init__(self, store, token):
        self.store = store
        self._token = hashlib.sha256(token.encode()).digest()

    def authorised(self, header):
        if not header or not header.startswith("Bearer "):
            return False
        given = hashlib.sha256(header[7:].encode()).digest()
        return hmac.compare_digest(given, self._token)

    # Each handler returns (status, payload). Payload is JSON-serialisable.
    def handle_admin(self, method, path, query, body):
        s = self.store
        if path == "/admin/api/articles" and method == "GET":
            return 200, s.summaries(query.get("collection"), query.get("q", ""))
        if path == "/admin/api/collections" and method == "GET":
            return 200, s.collections()
        if path == "/admin/api/export" and method == "GET":
            return 200, s.export(query.get("collection"))
        if path == "/admin/api/status" and method == "GET":
            return 200, [self._feed_status(c["name"]) for c in s.collections()]
        if path == "/admin/api/validate" and method == "POST":
            return 200, self._validate(body)
        if path == "/admin/api/import" and method == "POST":
            items = body if isinstance(body, list) else [body]
            return 200, s.import_many(
                items,
                collection=query.get("collection", "default"),
                publish=query.get("publish") == "1",
                replace=query.get("replace") == "1",
            )
        if path == "/admin/api/order" and method == "POST":
            if not isinstance(body, dict) or not isinstance(body.get("ids"), list):
                raise schema.ValidationError("body must be {collection, ids: []}")
            s.reorder(body.get("collection", "default"), body["ids"])
            return 200, {"ok": True}
        m = re.fullmatch(r"/admin/api/articles/(" + SEGMENT + r")(/publish|/collection)?", path)
        if m:
            article_id, action = m.group(1), m.group(2)
            if action == "/publish" and method == "POST":
                flag = body.get("published") if isinstance(body, dict) else None
                if not isinstance(flag, bool):
                    raise schema.ValidationError("body must be {published: true|false}")
                return self._found(s.set_published(article_id, flag))
            if action == "/collection" and method == "POST":
                name = body.get("collection") if isinstance(body, dict) else None
                return self._found(s.set_collection(article_id, name))
            if action is None and method == "GET":
                got = s.get(article_id)
                return (200, got) if got else (404, {"error": "not found"})
            if action is None and method == "PUT":
                if not isinstance(body, dict) or body.get("id") != article_id:
                    raise schema.ValidationError("body id must match the URL")
                article, result = s.put(body, collection=query.get("collection"))
                return 200, {"result": result, "article": article}
            if action is None and method == "DELETE":
                return self._found(s.delete(article_id))
        return 404, {"error": "not found"}

    @staticmethod
    def _found(ok):
        return (200, {"ok": True}) if ok else (404, {"error": "not found"})

    @staticmethod
    def _validate(body):
        items = body if isinstance(body, list) else [body]
        errors = []
        for i, item in enumerate(items):
            try:
                schema.validate_article(item)
            except schema.ValidationError as e:
                errors.append({"index": i, "error": str(e)})
        return {"checked": len(items), "errors": errors}

    def _feed_status(self, name):
        kept, skipped, body = self.store.feed(name)
        return {"collection": name, "served": len(kept), "bytes": len(body), "skipped": skipped}


class Handler(BaseHTTPRequestHandler):
    api = None
    server_version = "GreenleafServer"
    sys_version = ""

    def log_message(self, fmt, *args):  # keep tokens/paths out of default noisy logs
        sys.stderr.write("%s %s\n" % (self.address_string(), fmt % args))

    def _send(self, status, body=b"", ctype="application/json; charset=utf-8", extra=None):
        self.send_response(status)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Cache-Control", "no-cache")
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def _json(self, status, payload):
        self._send(status, json.dumps(payload, ensure_ascii=False).encode("utf-8"))

    def _route(self):
        parts = urlsplit(self.path)
        path = unquote(parts.path)
        query = {k: v[0] for k, v in parse_qs(parts.query).items()}
        method = "GET" if self.command == "HEAD" else self.command
        try:
            if path == "/healthz":
                return self._send(200, b"ok", "text/plain")
            if path == "/admin" or path == "/admin/":
                return self._send(
                    200,
                    (HERE / "admin.html").read_bytes(),
                    "text/html; charset=utf-8",
                    {"Content-Security-Policy": "default-src 'none'; script-src 'unsafe-inline'; "
                     "style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'"},
                )
            feed = re.fullmatch(r"/articles\.json|/c/([a-z0-9][a-z0-9_-]{0,31})/articles\.json", path)
            if feed and method == "GET":
                kept, _skipped, body = self.api.store.feed(feed.group(1) or "default")
                if not kept:
                    return self._json(404, {"error": "no published articles"})
                etag = '"%s"' % hashlib.sha256(body).hexdigest()[:32]
                return self._send(200, body, extra={"ETag": etag})
            if path.startswith("/admin/api/"):
                if not self.api.authorised(self.headers.get("Authorization")):
                    return self._send(
                        401, b'{"error":"unauthorised"}', extra={"WWW-Authenticate": "Bearer"}
                    )
                body = None
                if method in ("POST", "PUT"):
                    length = int(self.headers.get("Content-Length") or 0)
                    if length > MAX_BODY:
                        return self._json(413, {"error": "body too large"})
                    try:
                        body = json.loads(self.rfile.read(length).decode("utf-8"))
                    except (ValueError, UnicodeDecodeError):
                        return self._json(400, {"error": "invalid JSON"})
                status, payload = self.api.handle_admin(method, path, query, body)
                return self._json(status, payload)
            return self._json(404, {"error": "not found"})
        except schema.ValidationError as e:
            self._json(400, {"error": str(e)})
        except Exception as e:  # never leak internals to the client
            sys.stderr.write("error: %r\n" % (e,))
            self._json(500, {"error": "internal error"})

    do_GET = do_HEAD = do_POST = do_PUT = do_DELETE = _route


def make_server(store, token, host="127.0.0.1", port=8780):
    handler = type("BoundHandler", (Handler,), {"api": Api(store, token)})
    return ThreadingHTTPServer((host, port), handler)


# -- command line --------------------------------------------------------------


def load_articles(path):
    """Read articles from a .json (array or object), .jsonl, or a directory of them."""
    path = pathlib.Path(path)
    files = sorted(path.rglob("*.json*")) if path.is_dir() else [path]
    items, bad = [], []
    for file in files:
        try:
            text = file.read_text(encoding="utf-8")
            if file.suffix == ".jsonl":
                loaded = [json.loads(line) for line in text.splitlines() if line.strip()]
            else:
                data = json.loads(text)
                loaded = data if isinstance(data, list) else [data]
            items.extend(loaded)
        except (OSError, ValueError) as e:
            bad.append((str(file), str(e)))
    return items, bad


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--db", default=os.environ.get("GREENLEAF_DB", "greenleaf.db"))
    sub = ap.add_subparsers(dest="cmd", required=True)

    sv = sub.add_parser("serve", help="run the feed and admin server")
    sv.add_argument("--host", default="127.0.0.1")
    sv.add_argument("--port", type=int, default=8780)

    im = sub.add_parser("import", help="import articles from a JSON/JSONL file or a directory")
    im.add_argument("path")
    im.add_argument("--collection", default="default")
    im.add_argument("--publish", action="store_true", help="publish imported articles (default: drafts)")
    im.add_argument("--replace", action="store_true", help="overwrite articles with the same id")

    ex = sub.add_parser("export", help="write all articles to a JSON file")
    ex.add_argument("path")
    ex.add_argument("--collection")

    va = sub.add_parser("validate", help="validate a file without storing anything")
    va.add_argument("path")

    sub.add_parser("seed", help="load the four built-in sample articles as published")

    args = ap.parse_args(argv)

    if args.cmd == "validate":
        items, bad = load_articles(args.path)
        errors = Api._validate(items)["errors"]
        for file, err in bad:
            print(f"unreadable {file}: {err}")
        for e in errors:
            print(f"#{e['index']}: {e['error']}")
        print(f"{len(items)} articles, {len(errors)} invalid, {len(bad)} unreadable files")
        return 1 if errors or bad else 0

    store = Store(args.db)
    if args.cmd == "import":
        items, bad = load_articles(args.path)
        report = store.import_many(items, args.collection, args.publish, args.replace)
        for file, err in bad:
            print(f"unreadable {file}: {err}")
        for e in report["errors"][:50]:
            print(f"#{e['index']} {e['id']}: {e['error']}")
        if len(report["errors"]) > 50:
            print(f"... and {len(report['errors']) - 50} more errors")
        print(
            f"added {report['added']}, replaced {report['replaced']}, "
            f"skipped {report['skipped']} existing, {len(report['errors'])} invalid"
        )
        return 0
    if args.cmd == "seed":
        sample = HERE.parent / "app/src/main/assets/articles.json"
        items, _ = load_articles(sample)
        print(store.import_many(items, "default", publish=True, replace=True))
        return 0
    if args.cmd == "export":
        data = store.export(args.collection)
        pathlib.Path(args.path).write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"exported {len(data)} articles")
        return 0

    token = os.environ.get("GREENLEAF_ADMIN_TOKEN")
    if not token:
        token = secrets.token_urlsafe(24)
        print(f"GREENLEAF_ADMIN_TOKEN not set; temporary admin token: {token}")
    elif len(token) < 16:
        sys.exit("GREENLEAF_ADMIN_TOKEN must be at least 16 characters")
    server = make_server(store, token, args.host, args.port)
    print(f"Serving on http://{args.host}:{args.port}  admin UI: /admin  feed: /articles.json")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
        store.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
