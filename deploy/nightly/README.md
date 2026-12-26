# Nightly builds

`rembrowse-nightly.timer` runs `scripts/publish-nightly.sh` every night at 03:30 (local time) as a
systemd **user** service. The script builds the tip of the local branch `next` in its own
worktree, `~/RemBrowse/RemBrowser-nightly`, and publishes it to the app's Nightly update channel
(`https://rembrowse.com/nightly/`, the web root's `nightly/` folder) and to the GitHub pre-release
tagged `nightly`. If that commit is already published (on the site, as origin's tag `nightly` and
as the pre-release's APKs) it does nothing; if only the site has it, it redoes just the GitHub step.
See the script's header for every step and option.

## Before the first run

1. A local branch `next`, holding the work queued for the next stable release (`nightly` is only
   the pre-release's tag). Nightlies are built from it: merge finished work into it with
   `git merge --no-ff` to ship it. A merge counts once in the nightly's number, which stops at 98.
   After a stable release, bump `releaseVersion` on `next` too: a tag `vX.Y.Z` newer than it stops
   the run.
2. The build worktree. The first run creates it, with `signing` and `.env` linked to
   `../RemBrowser/` like the other worktrees. Run it once by hand:

   ```sh
   bash scripts/publish-nightly.sh --dry-run
   ```

   It builds and checks the release without publishing anything (add `--virustotal` to scan too).
3. Only for scanned runs (`--virustotal`, off by default): the VirusTotal key, found as
   `scripts/virustotal-scan.sh` describes: the `.env` link above, or `~/.config/virustotal/api_key`
   (mode 600).
4. `gh auth status` works. The script pushes branch `next` and tag `nightly` over HTTPS with gh's
   credential helper.
5. Lingering is on (`loginctl enable-linger`), so user timers run while nobody is logged in.

## Install

```sh
mkdir -p ~/.config/systemd/user
cp deploy/nightly/rembrowse-nightly.service deploy/nightly/rembrowse-nightly.timer ~/.config/systemd/user/
systemctl --user daemon-reload
systemctl --user enable --now rembrowse-nightly.timer
systemctl --user list-timers rembrowse-nightly.timer
```

Copy again and `daemon-reload` after changing the unit files here.

## Run now, logs, stop

```sh
systemctl --user start rembrowse-nightly.service     # a run now (waits for it to finish)
journalctl --user -u rembrowse-nightly.service -e    # the last run's output
systemctl --user disable --now rembrowse-nightly.timer
```

A failed run (a build error, a nightly number that isn't above the live one, or with `--virustotal`
a detection) shows as a failed unit; nothing is published then. With no new commits since the stable
tag there is nothing to build, which isn't a failure. After a stable release, the nightly number
starts again at 1 with the first commit after the release tag.

## Limits

The service runs at `Nice=10` with idle disk priority, `CPUQuota=400%` (Gradle runs with 4 workers),
`MemoryMax=8G` and `OOMScoreAdjust=500`. Gradle runs without its daemon and takes the shared lock
`/tmp/rembrowse-gradle.lock`, so it never builds at the same time as another RemBrowse build on
this machine that takes the same lock. To share another lock file, set `REMBROWSE_GRADLE_LOCK` to
its path (for the timer, with `Environment=` in the service).
