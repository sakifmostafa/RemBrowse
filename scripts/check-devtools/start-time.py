#!/usr/bin/env python3
"""Whether RemBrowse starts as fast as before: compares two builds of it on an Android emulator.

    python3 scripts/check-devtools/start-time.py <APK before> <APK after> [<starts of each>]

Use release builds, as a debug one starts several times slower. The same build differs more from one
installation to the next than two builds do, so both are put into one installation and take turns
there from start to start. Two times are taken, in milliseconds: until Android has the first picture
of the app ("window"), and from a link opened by another app until the engine asks a site for the
page ("page"). RemBrowse and its data are removed from the emulator before and after.
"""

import random
import statistics
import sys
import time

sys.dont_write_bytecode = True

from emulator import APP, Emulator, Site  # noqa: E402


class SideBySide:
    """Two builds in the folder of one installation, each with the code Android compiled of it."""

    def __init__(self, emulator, apks):
        self.emulator = emulator
        emulator.adb("uninstall", APP)
        # An incremental installation would have a file system of its own, where nothing can be exchanged
        said = emulator.adb("install", "--no-incremental", apks[0])
        if "Success" not in said:
            raise SystemExit("The app can't be installed: " + said)
        self.folder = emulator.shell("dirname $(pm path %s | cut -d: -f2)" % APP).strip()
        self.compile()
        emulator.adb("push", apks[1], self.folder + "/other.apk")
        self.run("chown system:system other.apk; chmod 644 other.apk; restorecon other.apk 2> /dev/null")
        # Android makes a new folder for the second one's code. It wouldn't write into one made here
        self.run("mv oat other.oat; mv base.apk x; mv other.apk base.apk; mv x other.apk")
        self.compile()
        self.there = 1

    def run(self, command):
        said = self.emulator.shell("cd '%s' && { %s; }" % (self.folder, command)).strip()
        if said:
            raise SystemExit("The builds can't be exchanged: " + said)

    def compile(self):
        """All of it, so that neither build gains by what Android learns from one start to the next."""
        said = self.emulator.shell("cmd package compile -m speed -f " + APP)
        if "base.odex" not in self.emulator.shell("ls '%s'/oat/*/" % self.folder):
            raise SystemExit("The app can't be compiled: " + said)

    def put(self, which):
        """Has the app start as this build the next time. Renaming leaves no work for the disk."""
        if which != self.there:
            self.run("for f in 'base.apk other.apk' 'oat other.oat'; do set -- $f; mv $1 x; mv $2 $1; mv x $2; done")
            self.there = which


def likely(differences):
    """What the typical difference is with a certainty of 95 %, judged by drawing from them again and again."""
    medians = [statistics.median(random.choices(differences, k=len(differences))) for _ in range(4000)]
    cuts = statistics.quantiles(medians, n=40)
    return cuts[0], cuts[-1]


def main():
    if len(sys.argv) not in (3, 4):
        raise SystemExit(__doc__)
    starts = int(sys.argv[3]) if len(sys.argv) == 4 else 40
    emulator = Emulator()
    site = Site(emulator)
    times = {"window": ([], []), "page": ([], [])}

    def start(which, number):
        """Opens a link while RemBrowse isn't running. The start page's own work is then out of the way."""
        emulator.stop()
        builds.put(which)
        address = "plain.html?%d" % number
        begun = time.monotonic()
        said = emulator.shell("am start -W -a android.intent.action.VIEW -d '%s' -n %s/.MainActivity" % (site.address(address), APP))
        while (asked := site.asked.get("/" + address)) is None:
            if time.monotonic() - begun > 60:
                raise SystemExit("The page never opened: " + said)
            time.sleep(0.01)
        window = next(int(line.split(":")[1]) for line in said.splitlines() if line.startswith("TotalTime"))
        time.sleep(1)
        return window, 1000 * (asked - begun)

    try:
        builds = SideBySide(emulator, sys.argv[1:3])
        # What it does only once comes first, and doesn't count
        for number in range(-6, 2 * starts):
            # The order is before, after, after, before, so that neither has the better moment
            which = (0, 1, 1, 0)[number % 4]
            window, page = start(which, number)
            if number >= 0:
                times["window"][which].append(window)
                times["page"][which].append(page)
            if number % 20 == 19:
                print("%d of %d" % (number + 1, 2 * starts), flush=True)
    finally:
        emulator.leave()
    for kind, (before, after) in times.items():
        differences = [b - a for a, b in zip(before, after)]
        print("%-6s before %d ms, after %d ms; the difference: %+d ms, and with 95 %% certainty between %+d and %+d" % (
            kind, statistics.median(before), statistics.median(after), statistics.median(differences), *likely(differences)))


if __name__ == "__main__":
    main()
