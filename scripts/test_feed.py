"""Integration test for a dedicated emulator with the debug APK and built-in feed."""
import http.server
import json
import pathlib
import re
import subprocess
import threading
import time
import xml.etree.ElementTree as ET

APP = "org.greenleaf.reader"
ROOT = pathlib.Path(__file__).resolve().parents[1]
ARTICLES = json.loads((ROOT / "app/src/main/assets/articles.json").read_text())
TITLE = "A Test From the Server"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True).strip()


def restart():
    adb("shell", "am", "force-stop", APP)
    adb("shell", "am", "start", "-W", "-n", APP + "/.MainActivity")


def find(label):
    for _ in range(3):
        time.sleep(.35)
        adb("shell", "uiautomator", "dump", "/data/local/tmp/greenleaf.xml")
        tree = ET.fromstring(adb("exec-out", "cat", "/data/local/tmp/greenleaf.xml"))
        for node in tree.iter("node"):
            if label in (node.get("text"), node.get("content-desc"), node.get("class")):
                return node
    raise AssertionError(f"Missing control: {label}")


def tap(label):
    node = find(label)
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    adb("shell", "input", "tap", str((x+right)//2), str((y+bottom)//2))


class Source(http.server.BaseHTTPRequestHandler):
    payload = [dict(ARTICLES[0], id="test", title=TITLE)]

    def do_GET(self):
        data = json.dumps(self.payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


def test():
    if adb("shell", "getprop", "ro.kernel.qemu") != "1":
        raise SystemExit("Use a dedicated emulator")
    restart()
    tap("我的")
    find("当前使用内置文章")
    with http.server.HTTPServer(("127.0.0.1", 0), Source) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        port = adb("reverse", "tcp:0", "tcp:" + str(server.server_port))
        try:
            tap("文章来源")
            tap("android.widget.EditText")
            adb("shell", "input", "text", f"http://127.0.0.1:{port}/articles.json")
            tap("同步")
            find("立即同步")
            tap("今日")
            find(TITLE)
            print("PASS: server content", flush=True)
            Source.payload = [dict(ARTICLES[0], quiz=[])]
            restart()
            find(TITLE)
            print("PASS: invalid response preserves cache", flush=True)
        finally:
            server.shutdown()
            adb("reverse", "--remove", "tcp:" + port)
    restart()
    find(TITLE)
    print("PASS: offline restart", flush=True)
    tap("我的")
    tap("文章来源")
    tap("使用内置")
    tap("今日")
    find(ARTICLES[0]["title"])
    print("PASS: built-in feed restored")


if __name__ == "__main__":
    test()
