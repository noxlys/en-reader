import copy
import json
import pathlib
import sys
import tempfile
import threading
import unittest
import urllib.error
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "server"))

import app  # noqa: E402
import schema  # noqa: E402
from store import Store  # noqa: E402

SAMPLES = json.loads((ROOT / "app/src/main/assets/articles.json").read_text(encoding="utf-8"))
TOKEN = "t" * 24


def make(i="a1"):
    return dict(copy.deepcopy(SAMPLES[0]), id=i)


class SchemaTest(unittest.TestCase):
    def test_built_in_samples_are_valid(self):
        for a in SAMPLES:
            schema.validate_article(a)

    def rejects(self, mutate):
        a = make()
        mutate(a)
        with self.assertRaises(schema.ValidationError):
            schema.validate_article(a)

    def test_rules_match_client(self):
        self.rejects(lambda a: a.update(id="bad id"))
        self.rejects(lambda a: a.update(id="x" * 65))
        self.rejects(lambda a: a.pop("intro"))
        self.rejects(lambda a: a.update(title="   "))
        self.rejects(lambda a: a.update(title="x" * 3001))
        self.rejects(lambda a: a["paragraphs"].clear())
        self.rejects(lambda a: a["paragraphs"].__setitem__(0, dict(a["paragraphs"][0], word="MIST")))
        self.rejects(lambda a: a.update(quiz=[]))
        self.rejects(lambda a: a["quiz"][0].update(answer=True))
        self.rejects(lambda a: a["quiz"][0].update(answer=1.0))
        self.rejects(lambda a: a["quiz"][0].update(answer=9))
        self.rejects(lambda a: a["quiz"][0].update(options=["only one"]))
        self.rejects(lambda a: a["quiz"][0].update(options=["a", " "]))
        self.rejects(lambda a: a.update(paragraphs=[a["paragraphs"][0]] * 51))

    def test_normalises_and_drops_unknown_keys(self):
        a = make()
        a["title"] = "  Padded  "
        a["secret"] = "x"
        out = schema.validate_article(a)
        self.assertEqual(out["title"], "Padded")
        self.assertNotIn("secret", out)

    def test_feed_limits(self):
        many = [dict(make(), id=f"n{i}") for i in range(130)]
        kept, skipped, _ = schema.fit_feed(many)
        self.assertEqual(len(kept), 100)
        self.assertEqual(len(skipped), 30)
        big = make()
        big["paragraphs"] = [dict(big["paragraphs"][0], en="mist " + "w " * 1400) for _ in range(50)]
        huge = [dict(big, id=f"h{i}") for i in range(30)]
        kept, skipped, body = schema.fit_feed([schema.validate_article(h) for h in huge])
        self.assertLessEqual(len(body), schema.MAX_FEED_BYTES)
        self.assertTrue(skipped)


class StoreTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.store = Store(str(pathlib.Path(self.dir.name) / "t.db"))

    def tearDown(self):
        self.store.close()
        self.dir.cleanup()

    def test_new_articles_are_drafts_and_updates_keep_state(self):
        self.store.put(make("a"))
        self.assertEqual(self.store.published("default"), [])
        self.store.set_published("a", True)
        self.store.put(dict(make("a"), title="Changed"))
        self.assertEqual(self.store.published("default")[0]["title"], "Changed")

    def test_import_reports_partial_failures(self):
        bad = make("bad")
        bad["quiz"] = []
        r = self.store.import_many([make("a"), bad, make("a"), "junk"], publish=True)
        self.assertEqual((r["added"], r["skipped"], len(r["errors"])), (1, 1, 2))
        self.assertEqual(len(self.store.published("default")), 1)
        r = self.store.import_many([dict(make("a"), title="New")], replace=True)
        self.assertEqual(r["replaced"], 1)
        self.assertTrue(self.store.get("a")["published"])  # replace keeps publish state

    def test_collections_and_order(self):
        self.store.import_many([make("a"), make("b"), make("c")], collection="x", publish=True)
        self.store.reorder("x", ["c", "a"])
        self.assertEqual([a["id"] for a in self.store.published("x")], ["c", "a", "b"])
        with self.assertRaises(schema.ValidationError):
            self.store.reorder("x", ["nope"])
        with self.assertRaises(schema.ValidationError):
            self.store.import_many([make("z")], collection="Bad Name")
        self.store.set_collection("b", "y")
        self.assertEqual([c["name"] for c in self.store.collections()], ["x", "y"])

    def test_failed_import_rolls_back(self):
        class Boom:
            def __iter__(self):
                yield make("ok")
                raise RuntimeError("boom")

        with self.assertRaises(RuntimeError):
            self.store.import_many(Boom())
        self.assertIsNone(self.store.get("ok"))


class HttpTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.dir = tempfile.TemporaryDirectory()
        cls.store = Store(str(pathlib.Path(cls.dir.name) / "t.db"))
        cls.server = app.make_server(cls.store, TOKEN, "127.0.0.1", 0)
        cls.base = f"http://127.0.0.1:{cls.server.server_address[1]}"
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.store.close()
        cls.dir.cleanup()

    def call(self, method, path, body=None, token=TOKEN):
        req = urllib.request.Request(self.base + path, method=method)
        if token:
            req.add_header("Authorization", "Bearer " + token)
        data = None if body is None else json.dumps(body).encode()
        try:
            with urllib.request.urlopen(req, data) as r:
                return r.status, json.loads(r.read() or b"null"), r.headers
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read() or b"null"), e.headers

    def test_auth_required_for_admin_only(self):
        self.assertEqual(self.call("GET", "/admin/api/articles", token=None)[0], 401)
        self.assertEqual(self.call("GET", "/admin/api/articles", token="wrong" * 5)[0], 401)
        with urllib.request.urlopen(self.base + "/admin") as r:
            self.assertIn(b"<html", r.read())

    def test_publish_flow_serves_client_format(self):
        s, _, _ = self.call("GET", "/articles.json", token=None)
        self.assertEqual(s, 404)
        s, r, _ = self.call("PUT", "/admin/api/articles/f1", make("f1"))
        self.assertEqual((s, r["result"]), (200, "added"))
        self.assertEqual(self.call("GET", "/articles.json", token=None)[0], 404)  # still a draft
        self.assertEqual(self.call("POST", "/admin/api/articles/f1/publish", {"published": True})[0], 200)
        s, feed, h = self.call("GET", "/articles.json", token=None)
        self.assertEqual(s, 200)
        self.assertIn("application/json", h["Content-Type"])
        self.assertTrue(h["ETag"])
        self.assertEqual(feed[0]["id"], "f1")
        self.assertEqual(schema.validate_article(feed[0]), feed[0])
        # per-collection URL
        self.call("POST", "/admin/api/import?collection=side&publish=1", [make("s1")])
        s, side, _ = self.call("GET", "/c/side/articles.json", token=None)
        self.assertEqual([a["id"] for a in side], ["s1"])
        self.assertEqual(self.call("GET", "/c/Bad/articles.json", token=None)[0], 404)

    def test_errors_do_not_leak(self):
        s, r, _ = self.call("PUT", "/admin/api/articles/e1", dict(make("e1"), quiz=[]))
        self.assertEqual(s, 400)
        s, r, _ = self.call("PUT", "/admin/api/articles/e1", make("other"))
        self.assertEqual(s, 400)
        self.assertEqual(self.call("DELETE", "/admin/api/articles/missing")[0], 404)
        s, r, _ = self.call("POST", "/admin/api/validate", [make("v"), {"id": "x"}])
        self.assertEqual((r["checked"], len(r["errors"])), (2, 1))


if __name__ == "__main__":
    unittest.main()
