"""What check.py uses: an Android emulator over adb, RemBrowse's engine over its automation port,
and the pages to inspect. Needs Python 3 and adb, nothing else."""

import html
import http.server
import json
import os
import re
import shutil
import socket
import subprocess
import threading
import time

APP = "com.rembrowser.rembrowse"
HERE = os.path.dirname(os.path.abspath(__file__))


class Failed(Exception):
    """A check found something wrong."""


class Emulator:
    """An emulator with root access, so a "Google APIs" image and not a "Google Play" one."""

    PORT = 2828
    # Many emulators for tests have none. Pages are then asked to move less, and Mozilla's tools say
    # so in a line that takes room
    ANIMATIONS = "window_animation_scale", "transition_animation_scale", "animator_duration_scale"

    def __init__(self):
        sdk = os.environ.get("ANDROID_HOME", os.path.expanduser("~/Android/Sdk"))
        self.adb_path = shutil.which("adb") or os.path.join(sdk, "platform-tools", "adb")
        self.serial = None
        running = re.findall(r"^(emulator-\d+)\s+device", self.adb("devices"), re.M)
        self.serial = os.environ.get("ANDROID_SERIAL") or (running[0] if len(running) == 1 else None)
        # The checks remove RemBrowse and its data first: never on somebody's own device
        if not (self.serial or "").startswith("emulator-"):
            raise SystemExit("Start one emulator, or name it in ANDROID_SERIAL. Running: %s" % (running or "none"))
        if "uid=0" not in self.shell("id"):
            self.adb("root")
            self.adb("wait-for-device")
        self.screen_before = [re.search(r"Override \w+: (\S+)", self.shell("wm " + what)) for what in ("size", "density")]
        self.animations_before = {name: self.shell("settings get global " + name).strip() for name in self.ANIMATIONS}
        self.animations(dict.fromkeys(self.ANIMATIONS, "1"))

    def raw(self, *arguments, seconds=120, **options):
        serial = ["-s", self.serial] if self.serial else []
        try:
            return subprocess.run([self.adb_path, *serial, *arguments], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                  timeout=seconds, **options).stdout
        except subprocess.TimeoutExpired:
            raise SystemExit("The emulator no longer answers, as happens when its graphics hang. Start it anew") from None

    def adb(self, *arguments):
        return self.raw(*arguments).decode("utf-8", "replace")

    def shell(self, command):
        return self.adb("shell", command)

    def feed(self, command):
        """Starts a command that hears from us as long as it runs."""
        return subprocess.Popen([self.adb_path, "-s", self.serial, "shell", command], stdin=subprocess.PIPE,
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def shows_keyboard(self):
        return "mInputShown=true" in self.shell("dumpsys input_method")

    def picture(self, path):
        with open(path, "wb") as file:
            file.write(self.raw("exec-out", "screencap", "-p"))

    def screen(self, size=None, density=None):
        """Another screen; without a size and a density, the one that was there before the checks."""
        before = [found[1] if found else "reset" for found in self.screen_before]
        self.shell("wm size %s; wm density %s" % (size or before[0], density or before[1]))

    def animations(self, scales):
        for name, scale in scales.items():
            # What nobody has set is "null"
            self.shell("settings delete global " + name if scale == "null" else "settings put global %s %s" % (name, scale))

    def dp(self, length):
        """That many dp in pixels."""
        density = re.findall(r"density: (\d+)", self.shell("wm density"))[-1]
        return length * int(density) / 160

    def find(self, name):
        """The middle of what says `name` in RemBrowse's own interface, or is called so; None without one."""
        path = "/data/local/tmp/check-devtools.xml"
        shown = self.shell("uiautomator dump {0} >/dev/null 2>&1; cat {0}; rm -f {0}".format(path))
        for node in re.findall(r"<node [^>]*>", shown):
            if name in map(html.unescape, re.findall(r' (?:text|content-desc)="([^"]*)"', node)):
                left, top, right, bottom = map(int, re.findall(r"-?\d+", re.search(r'bounds="([^"]*)"', node)[1]))
                return (left + right) // 2, (top + bottom) // 2
        return None

    # Input as from a finger, a mouse and a keyboard

    def tap(self, x, y):
        self.shell("input tap %d %d" % (x, y))

    def hold(self, x, y):
        self.shell("input swipe %d %d %d %d 900" % (x, y, x, y))

    def click(self, x, y):
        self.bench("click", x=x, y=y)

    def key(self, *keys):
        self.shell("input %s %s" % ("keycombination" if len(keys) > 1 else "keyevent", " ".join(keys)))

    def type(self, text):
        self.shell("input text '%s'" % text.replace("'", "'\\''").replace(" ", "%s"))

    def right_click(self, x, y):
        self.bench("right-click", x=x, y=y)

    def bench(self, method, arg=None, **extras):
        """Calls the debug build's DevToolsBench, which opens and closes the tools as the browser will."""
        command = "content call --uri content://%s.devtoolsbench --method %s" % (APP, method)
        if arg is not None:
            command += " --arg '%s'" % arg
        for name, value in extras.items():
            # A fraction of a pixel would be dropped without a word
            value = int(value) if isinstance(value, float) else value
            kind = {bool: "b", int: "i"}.get(type(value), "s")
            command += " --extra %s:%s:%s" % (name, kind, str(value).lower() if kind == "b" else value)
        answer = self.shell(command)
        for _ in range(5):
            # On a slow computer RemBrowse can be too busy starting to answer; asking changes nothing
            if method != "state" or "TimeoutException" not in answer:
                break
            answer = self.shell(command)
        found = re.search(r"answer=(.*)}\]\s*$", answer, re.S)
        if not found or not found[1].startswith("{"):
            raise Failed("The bench said: " + answer.strip()[:500])
        return json.loads(found[1])

    # RemBrowse

    def install(self, apk):
        self.adb("uninstall", APP)
        said = self.adb("install", "-r", apk)
        if "Success" not in said:
            raise SystemExit("The app can't be installed: " + said)
        # Started once, for the settings it gives the engine. They are passed on below in the file
        # for debugging, which the engine reads only without the app's own
        self.start()
        time.sleep(3)
        self.stop()
        own = "/data/data/%s/files/geckoview-config.yaml" % APP
        settings = re.findall(r"^  \S+: .*$", self.shell("cat " + own), re.M)
        self.shell("rm {0}; mkdir {0}; touch {0}/keep; chown -R $(stat -c %u:%g /data/data/{1}) {0}; restorecon -R {0}"
                   .format(own, APP))
        self.settings(settings)
        self.shell("am set-debug-app --persistent " + APP)

    def settings(self, settings):
        lines = ["env:", "  MOZ_REMOTE_ALLOW_SYSTEM_ACCESS: 1", "args:", "  - --marionette", "  - --remote-allow-system-access",
                 "prefs:", "  marionette.port: %d" % self.PORT,
                 # The engine draws without the emulator's graphics: those hang for good soon after the
                 # colour picker's magnifier shows (glBufferDataSyncAEMU_enc never returns)
                 "  gfx.webrender.software: true", *settings]
        # In a new profile the engine updates its own lists (certificates, dangerous sites) within the
        # first minute, amid what a check watches. Here it has just done so, and does again tomorrow
        now = int(self.shell("date +%s"))
        lines += ["  app.update.lastUpdateTime.services-settings-poll-changes: %d" % (now - 60),
                  *("  browser.safebrowsing.provider.%s.nextupdatetime: '%d000'" % (provider, now + 86400)
                    for provider in ("mozilla", "google4", "google5"))]
        path = "/data/local/tmp/%s-geckoview-config.yaml" % APP
        self.raw("shell", "cat > %s; chmod 644 %s" % (path, path), input="\n".join(lines).encode() + b"\n")

    def start(self):
        self.raw("shell", "am start -W -n %s/.MainActivity" % APP, seconds=30)

    def stop(self):
        # The emulator's graphics can hang for good when an app is killed while it draws, or when the
        # next one starts to draw before the emulator is done with the killed one
        self.shell("input keyevent HOME; sleep 1; am force-stop %s; sleep 2" % APP)

    def view(self, address):
        self.shell("am start -W -a android.intent.action.VIEW -d '%s' -n %s/.MainActivity" % (address, APP))

    def process(self):
        return self.shell("pidof -s " + APP).strip()

    def leave(self):
        """As it was before, but for RemBrowse, which is gone."""
        self.adb("uninstall", APP)
        self.shell("am clear-debug-app; rm -f /data/local/tmp/%s-geckoview-config.yaml" % APP)
        self.adb("forward", "--remove", "tcp:%d" % self.PORT)
        self.adb("reverse", "--remove", "tcp:%d" % Site.PORT)
        self.screen()
        self.animations(self.animations_before)


class Keyboard:
    """
    A keyboard that Android takes for a real one, as long as it is there. What `input` types comes
    from none, and a keyboard app may keep such keys and type them itself.
    """

    # Linux's numbers for the keys of a US keyboard
    KEYS = {"\n": 28, " ": 57, **{letter: first + place for first, row in (
        (2, "1234567890-"), (16, "qwertyuiop"), (30, "asdfghjkl"), (44, "zxcvbnm")) for place, letter in enumerate(row)}}
    SHIFT = 42

    def __init__(self, emulator):
        self.process = emulator.feed("uinput -")
        self.tell("register", name="Keyboard of check-devtools", vid=1, pid=1, bus="usb", configuration=[
            {"type": 100, "data": [1]}, {"type": 101, "data": sorted([self.SHIFT, *self.KEYS.values()])}])
        # Android and its keyboard app take a while to get used to it
        time.sleep(6)
        # `uinput` dates a keyboard's first event back to when it was plugged in. Android takes that key
        # for one held ever since and repeats it at once, so it mustn't be a letter
        self.press(self.SHIFT)

    def tell(self, command, **what):
        self.process.stdin.write(json.dumps({"id": 1, "command": command, **what}).encode() + b"\n")
        self.process.stdin.flush()

    def press(self, key):
        for is_down in (1, 0):
            self.tell("inject", events=[1, key, is_down, 0, 0, 0])
            self.tell("delay", duration=30 if is_down else 90)

    def type(self, text):
        for letter in text:
            self.press(self.KEYS[letter])
        time.sleep(len(text) * 0.13 + 0.5)

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.process.stdin.close()
        self.process.wait(20)


class Engine:
    """Runs scripts in the engine over its automation port (Marionette). Only this debugging
    session has one: RemBrowse itself never opens it."""

    def __init__(self, emulator):
        emulator.adb("forward", "tcp:%d" % Emulator.PORT, "tcp:%d" % Emulator.PORT)
        self.number = 0
        self.window = None
        for _ in range(60):
            try:
                self.socket = socket.create_connection(("127.0.0.1", Emulator.PORT), 20)
                self.read()
                self.socket.settimeout(90)
                break
            except TimeoutError:
                raise SystemExit("RemBrowse started, but its engine says nothing, as when the emulator's graphics hang") from None
            except (OSError, EOFError):
                time.sleep(0.5)
        else:
            raise SystemExit("The engine's automation port doesn't answer")
        self.command("WebDriver:NewSession", capabilities={"alwaysMatch": {"unhandledPromptBehavior": "ignore"}})
        with open(os.path.join(HERE, "engine.js"), encoding="utf-8") as file:
            self.helpers = file.read()

    def read(self):
        size = b""
        while not size.endswith(b":"):
            byte = self.socket.recv(1)
            if not byte:
                raise EOFError
            size += byte
        content = b""
        while len(content) < int(size[:-1]):
            content += self.socket.recv(int(size[:-1]) - len(content))
        return json.loads(content)

    def command(self, name, **parameters):
        self.number += 1
        message = json.dumps([0, self.number, name, parameters]).encode()
        self.socket.sendall(b"%d:%s" % (len(message), message))
        while True:
            kind, number, error, result = self.read()
            if kind == 1 and number == self.number:
                if error:
                    raise Failed("%s: %s" % (error.get("error"), error.get("message")))
                return result

    def chrome(self, script, *arguments):
        """Runs `script`, the body of an async function, with the engine's own rights and engine.js."""
        # In the window of any tab, so there must be one with a page
        windows = self.windows("chrome")
        if not windows:
            raise Failed("No page is open to run a script beside")
        if self.window not in windows:
            self.switch(windows[0])
        return self.execute(self.helpers + script, arguments, "system")

    def windows(self, context):
        """The windows of the open tabs, for scripts in the "chrome" beside a page or in its "content"."""
        self.command("Marionette:SetContext", value=context)
        return self.command("WebDriver:GetWindowHandles")

    def switch(self, window):
        self.command("WebDriver:SwitchToWindow", handle=window, focus=False)
        self.window = window

    def page(self, script, *arguments, address="localhost", sandbox=None):
        """Runs `script` in the page whose address has `address` in it; in its "system" sandbox with the engine's own rights."""
        for handle in self.windows("content"):
            self.switch(handle)
            if address in self.command("WebDriver:GetCurrentURL")["value"]:
                return self.execute(script, arguments, sandbox)
        raise Failed("No page with %s is open" % address)

    def execute(self, script, arguments, sandbox):
        body = ("const done = arguments[arguments.length - 1]; const args = [...arguments].slice(0, -1);"
                "(async () => {%s})().then(value => done({ value }), error => done({ error: `${error}\n${error?.stack}` }));" % script)
        answer = self.command("WebDriver:ExecuteAsyncScript", script=body, args=list(arguments), newSandbox=False,
                              **({"sandbox": sandbox} if sandbox else {}))["value"]
        if "error" in answer:
            raise Failed(answer["error"])
        return answer.get("value")

    def close(self):
        try:
            self.command("WebDriver:DeleteSession")
        except (OSError, EOFError, Failed):
            pass
        self.socket.close()


class Site:
    """Serves the pages in site/, on the emulator too, and notes when they are asked for."""

    PORT = 8123

    def __init__(self, emulator):
        site = self

        class Handler(http.server.SimpleHTTPRequestHandler):
            def __init__(self, *arguments):
                super().__init__(*arguments, directory=os.path.join(HERE, "site"))

            def translate_path(self, path):
                # /may-keep/<word>/… is the same as /…, but the browser may keep it on its disk
                return super().translate_path(re.sub(r"^/may-keep/[^/]+", "", path))

            def do_GET(self):
                site.asked.setdefault(self.path, time.monotonic())
                if self.path.startswith(("/to?", "/later?")):
                    where, address = self.path.split("?", 1)
                    self.send_response(302 if where == "/to" else 200)
                    self.send_header(*(("Location", address) if where == "/to" else ("Refresh", "0;url=" + address)))
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                elif self.path.startswith("/data"):
                    self.answer("application/json", b'{"answer": 42}')
                else:
                    super().do_GET()

            def do_POST(self):
                site.asked.setdefault(self.path, time.monotonic())
                size = int(self.headers.get("Content-Length", 0))
                self.answer("text/plain", b"got " + self.rfile.read(size))

            def answer(self, kind, content):
                self.send_response(200)
                self.send_header("Content-Type", kind)
                self.send_header("Content-Length", str(len(content)))
                self.send_header("Set-Cookie", "biscuit=plain; Path=/")
                self.end_headers()
                self.wfile.write(content)

            def end_headers(self):
                self.send_header("X-Check", "from the test site")
                self.send_header("Cache-Control", "max-age=600" if self.path.startswith("/may-keep/") else "no-store")
                if self.path.endswith("?sandbox"):
                    self.send_header("Content-Security-Policy", "sandbox allow-scripts")
                super().end_headers()

            def log_message(self, *_):
                pass

        # When each address was asked for first
        self.asked = {}
        self.server = http.server.ThreadingHTTPServer(("127.0.0.1", self.PORT), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        emulator.adb("reverse", "tcp:%d" % self.PORT, "tcp:%d" % self.PORT)

    def address(self, path="", host="localhost"):
        return "http://%s:%d/%s" % (host, self.PORT, path)
