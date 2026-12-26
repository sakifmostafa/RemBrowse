#!/usr/bin/env bash
# Builds and publishes a RemBrowse nightly: the app's Nightly update channel at
# https://rembrowse.com/nightly/ (the web root's nightly/ folder, default ~/RemBrowse/www/nightly)
# and the GitHub pre-release tagged `nightly`. Run nightly by deploy/nightly/rembrowse-nightly.timer.
#
#   bash scripts/publish-nightly.sh                    # build the tip of the local branch next
#   bash scripts/publish-nightly.sh --branch main      # first fast-forward next to main, then build
#   bash scripts/publish-nightly.sh --force            # build even if this commit is already published
#   bash scripts/publish-nightly.sh --dry-run          # everything up to publishing: no web root, no GitHub
#   bash scripts/publish-nightly.sh --skip-build <dir> # use a folder publishApk already wrote (for tests)
#   bash scripts/publish-nightly.sh --virustotal       # also scan the APKs on VirusTotal (off by default)
#   bash scripts/publish-nightly.sh --allow-detections # with --virustotal: publish even if an engine flags a file
#   bash scripts/publish-nightly.sh --allow-older      # publish even if nightly/ has a newer versionCode
#
# Steps:
#  1. The build worktree (default ~/RemBrowse/RemBrowser-nightly, REMBROWSE_NIGHTLY_DIR overrides
#     it) is created with `git worktree add` on branch next if missing, with signing/ (and .env,
#     for the VirusTotal key) linked to ../RemBrowser/ as in the other worktrees. Each run resets it
#     to the tip of next, so it must never be edited by hand.
#  2. The nightly number N is the count of commits on next's own line since the tag v<releaseVersion>
#     (the last stable version, from app/build.gradle.kts): a branch merged into it counts once,
#     however many commits it brings. The version is <nextVersion>-nightly.N, or X.Y.(Z+1)-nightly.N
#     when nextVersion isn't above releaseVersion. N must be 1..98, and above the live nightly's of
#     the same version: the app offers only what is newer than itself. Merge into next with --no-ff.
#     A fast-forward to a branch that next was merged into makes that branch's line next's own, and
#     N can go down.
#     The v* tags are fetched first: a tag vX.Y.Z above releaseVersion (a stable release tagged
#     without bumping it) stops the run. So do commits since the stable tag whose messages, author
#     or committer carry names or trailers that must not reach the public repo.
#  3. If nightly/update.json already names this commit, and origin's tag nightly points at it, and
#     the GitHub pre-release has this version's APKs, it stops here ("nothing new", exit 0). If
#     only nightly/ is current (an earlier run failed on GitHub), it skips steps 4 to 6 and redoes
#     step 7 with the files already in nightly/ ("GitHub only").
#  4. ./gradlew publishApk builds the signed APKs and update.json into a staging folder (one Gradle
#     build at a time on this machine, through the lock file REMBROWSE_GRADLE_LOCK, by default
#     /tmp/rembrowse-gradle.lock, with 4 workers).
#  5. The manifest and APKs are checked as scripts/publish-to-site.sh checks a release. With
#     --virustotal they are also scanned with scripts/virustotal-scan.sh --dir, and detections stop
#     the publish; nightlies are not scanned by default (stable releases always are).
#  6. nightly/ is switched over by renames: the APKs, then virustotal.json (scanned builds only;
#     otherwise an older one is removed), then update.json, so a
#     phone never sees a version before its APK is fully there. The stable files are never touched.
#  7. The tag nightly is moved to the built commit, branch next and the tag are pushed, and the
#     GitHub pre-release gets the APKs as RemBrowse-nightly-<abi>.apk and notes listing the commits
#     since the stable version. It stays a pre-release and is never marked "Latest".
set -euo pipefail

# Everything runs from main, which bash reads in full before running it: step 1 may rewrite this
# very file when the script runs from the build worktree.
main() {
  local ROOT WT WWW NIGHTLY CHECK_URL GRADLE_LOCK REMOTE PACKAGE CERT_SHA256
  ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
  WT="${REMBROWSE_NIGHTLY_DIR:-$HOME/RemBrowse/RemBrowser-nightly}"
  WWW="${REMBROWSE_WWW:-$HOME/RemBrowse/www}"
  NIGHTLY="$WWW/nightly"
  CHECK_URL="${REMBROWSE_SITE_CHECK_URL:-http://127.0.0.1:8474/}"
  GRADLE_LOCK="${REMBROWSE_GRADLE_LOCK:-/tmp/rembrowse-gradle.lock}"
  # The remote the tags come from and go to (another one only for tests)
  REMOTE="${REMBROWSE_NIGHTLY_REMOTE:-origin}"
  PACKAGE="com.rembrowser.rembrowse"
  CERT_SHA256="f1a5306a47e4be78ad7fb0c1418871e3a6c9a8351349e24239db20b475b2be06"
  ABIS=(arm64-v8a x86_64)

  local BRANCH="" FORCE=0 DRY=0 SKIP_BUILD="" SCAN=0 ALLOW_DETECTIONS=0 ALLOW_OLDER=0
  while [ $# -gt 0 ]; do
    case "$1" in
      --branch) [ $# -ge 2 ] && [ -n "$2" ] || fail "--branch needs a branch name"; BRANCH="$2"; shift ;;
      --force) FORCE=1 ;;
      --dry-run) DRY=1 ;;
      --skip-build)
        [ $# -ge 2 ] && [ -d "$2" ] || fail "--skip-build needs a folder that publishApk wrote"
        SKIP_BUILD="$(cd "$2" && pwd)"; shift ;;
      --virustotal) SCAN=1 ;;
      --allow-detections) ALLOW_DETECTIONS=1 ;;
      --allow-older) ALLOW_OLDER=1 ;;
      -h|--help) sed -n '2,/^set -euo/{/^set -euo/d;s/^# \{0,1\}//;p}' "${BASH_SOURCE[0]}"; return 0 ;;
      *) fail "unknown option: $1 (options: --branch <name>, --force, --dry-run, --skip-build <dir>, --virustotal, --allow-detections, --allow-older)" ;;
    esac
    shift
  done
  [ "$DRY" = 1 ] && echo "==> Dry run: nothing is published and GitHub is not touched"

  # One nightly at a time. The lock is a file of its own, not this script: step 1 can replace it.
  exec 9> "${XDG_RUNTIME_DIR:-/tmp}/rembrowse-nightly.lock"
  flock -n 9 || fail "another nightly publish is running"

  # ---- 1. The build worktree, at the tip of next ----
  local common
  common="$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir)"
  if [ ! -e "$WT" ]; then
    echo "==> Creating the build worktree $WT (branch next)"
    if git -C "$ROOT" show-ref --verify --quiet refs/heads/next; then
      git -C "$ROOT" worktree add -q "$WT" next
    elif [ -n "$BRANCH" ]; then
      local start
      start="$(resolve_branch "$ROOT" "$BRANCH")"
      git -C "$ROOT" worktree add -q -b next "$WT" "$start"
    else
      fail "there is no local branch next: create it (git branch next <commit>) or pass --branch <name>"
    fi
  fi
  [ "$(git -C "$WT" rev-parse --path-format=absolute --git-common-dir 2>/dev/null)" = "$common" ] \
    || fail "$WT is not a worktree of this repository"
  [ "$(git -C "$WT" symbolic-ref -q HEAD || true)" = refs/heads/next ] \
    || fail "$WT doesn't have branch next checked out"
  local link
  for link in signing .env; do
    if [ ! -e "$WT/$link" ] && [ ! -L "$WT/$link" ] && [ -e "$(dirname "$WT")/RemBrowser/$link" ]; then
      ln -s "../RemBrowser/$link" "$WT/$link"
    fi
  done
  if [ -z "$SKIP_BUILD" ] && [ ! -d "$WT/signing" ]; then
    soft_fail "$WT/signing not found: the release build needs the signing keys"
  fi

  # The worktree is only ever changed by this script: put its files back to the branch tip (another
  # worktree may have moved the branch), drop stray files (ignored ones, such as signing/, .env and
  # the build caches, stay), then move to --branch if given
  git -C "$WT" reset -q --hard HEAD
  git -C "$WT" clean -q -fd
  if [ -n "$BRANCH" ]; then
    local src
    src="$(resolve_branch "$WT" "$BRANCH")"
    echo "==> Fast-forwarding next to $BRANCH"
    git -C "$WT" merge -q --ff-only "$src" || fail "next can't be fast-forwarded to $BRANCH"
  fi
  local SHA SUBJECT
  SHA="$(git -C "$WT" rev-parse --verify HEAD)"
  SUBJECT="$(git -C "$WT" log -1 --format=%s HEAD)"
  echo "==> Building nightly at ${SHA:0:12}: $SUBJECT"

  # ---- 2. Nightly number and version ----
  local RV NV TAG N VMAJ VMIN VPATCH NMAJ NMIN NPATCH EXPECTED_VN
  RV="$(sed -n 's/^[[:space:]]*val releaseVersion = "\([0-9]\{1,4\}\.[0-9]\{1,4\}\.[0-9]\{1,4\}\)".*/\1/p' "$WT/app/build.gradle.kts" | head -n1)"
  [ -n "$RV" ] || fail "app/build.gradle.kts has no line val releaseVersion = \"X.Y.Z\""
  NV="$(sed -n 's/^[[:space:]]*val nextVersion = "\([0-9]\{1,4\}\.[0-9]\{1,2\}\.[0-9]\{1,2\}\)".*/\1/p' "$WT/app/build.gradle.kts" | head -n1)"
  [ -n "$NV" ] || fail "app/build.gradle.kts has no line val nextVersion = \"X.Y.Z\""
  TAG="v$RV"
  if ! git -C "$WT" rev-parse -q --verify "refs/tags/$TAG^{commit}" > /dev/null; then
    echo "==> Fetching tag $TAG"
    git -C "$WT" fetch -q --no-tags "$REMOTE" "refs/tags/$TAG:refs/tags/$TAG" || fail "tag $TAG not found here or on $REMOTE"
  fi
  # A stable release tagged without bumping releaseVersion: nightlies numbered from releaseVersion
  # would be below it. The v* tags are fetched first (an existing tag is never overwritten).
  git -C "$WT" fetch -q --no-tags "$REMOTE" 'refs/tags/v*:refs/tags/v*' 2>/dev/null \
    || echo "    couldn't fetch the v* tags from $REMOTE: checking the local ones only" >&2
  local newer
  newer="$(newer_release_tag "$WT" "$RV")"
  [ -z "$newer" ] || fail "the tag $newer is newer than releaseVersion $RV: a stable release was tagged without bumping it. Set releaseVersion in app/build.gradle.kts to that release (on next too) first"
  git -C "$WT" merge-base --is-ancestor "refs/tags/$TAG" "$SHA" || fail "next doesn't contain $TAG: merge the release into it first"
  N="$(git -C "$WT" rev-list --count --first-parent "refs/tags/$TAG..$SHA")"
  if [ "$N" -lt 1 ]; then
    # Normal right after a stable release, so not a failure: the timer shouldn't show one
    echo "nothing new since $TAG (0 commits): no nightly to build"
    exit 0
  fi
  [ "$N" -le 98 ] || fail "$N commits on next's own line since $TAG: nightly numbers stop at 98, release a stable version first"
  IFS=. read -r VMAJ VMIN VPATCH <<< "$RV"
  IFS=. read -r NMAJ NMIN NPATCH <<< "$NV"
  # As ReleaseVersions.next
  if (( 10#$NMAJ * 10000 + 10#$NMIN * 100 + 10#$NPATCH > 10#$VMAJ * 10000 + 10#$VMIN * 100 + 10#$VPATCH )); then
    EXPECTED_VN="$NV-nightly.$N"
  else
    EXPECTED_VN="$VMAJ.$VMIN.$((10#$VPATCH + 1))-nightly.$N"
  fi
  echo "    releaseVersion $RV, $N commit(s) on next's own line since $TAG: nightly $N, versionName $EXPECTED_VN"
  public_repo_guard "$WT" "$TAG" "$SHA"

  # ---- 3. Already published? ----
  local GITHUB_ONLY=0 live_commit=""
  if [ -f "$NIGHTLY/update.json" ] && [ "$FORCE" = 0 ]; then
    live_commit="$(json_get "$NIGHTLY/update.json" commit 2>/dev/null || true)"
  fi
  if [ "$live_commit" = "$SHA" ]; then
    local why
    if why="$(github_current "$WT" "$SHA" "$NIGHTLY/update.json")"; then
      echo "nothing new: nightly/update.json, $REMOTE's tag nightly and the pre-release already have commit ${SHA:0:12} (use --force to rebuild)"
      return 0
    fi
    GITHUB_ONLY=1
    echo "    decision: GitHub only (nightly/ already has ${SHA:0:12}, but $why): no build, nightly/ is left as it is"
  else
    local live_name=none
    [ ! -f "$NIGHTLY/update.json" ] || live_name="$(json_get "$NIGHTLY/update.json" versionName 2>/dev/null || echo none)"
    if [ "$FORCE" = 0 ] && [ "$ALLOW_OLDER" = 0 ] && [[ "$live_name" =~ ^(.*-nightly\.)([0-9]{1,9})$ ]] \
      && [ "${BASH_REMATCH[1]}$N" = "$EXPECTED_VN" ] && [ "$N" -le "${BASH_REMATCH[2]}" ]; then
      fail "nightly $N isn't above the live $live_name, so no app would offer it. If next was fast-forwarded to a branch it had been merged into, set it back to $REMOTE/next, the last one published, and merge that branch with --no-ff. If not, raise nextVersion in app/build.gradle.kts"
    fi
    echo "    decision: publish (live nightly: $live_name)"
  fi

  # ---- 4. Build ----
  local STAGE
  if [ "$GITHUB_ONLY" = 1 ]; then
    # What is already live, checked again below before it goes to GitHub
    STAGE="$NIGHTLY"
  elif [ -n "$SKIP_BUILD" ]; then
    STAGE="$SKIP_BUILD"
    echo "==> Skipping the build: using $STAGE"
  else
    STAGE="$WT/build/nightly"
    rm -rf -- "${STAGE:?}"
    mkdir -p "$STAGE"
    if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/android-sdk/jdk-21/bin/java" ]; then
      export JAVA_HOME="$HOME/android-sdk/jdk-21"
    fi
    [ -n "${JAVA_HOME:-}" ] && export PATH="$JAVA_HOME/bin:$PATH"
    echo "==> Building into $STAGE (waits for any other Gradle build on this machine)"
    # --no-daemon: the build runs (and ends) inside this process tree, so the timer's CPU and memory
    # limits apply to it and nothing is left running afterwards
    (cd "$WT" && flock "$GRADLE_LOCK" ./gradlew --max-workers=4 --no-daemon \
      -Prembrowse.channel=nightly -Prembrowse.nightlyNumber="$N" -Prembrowse.publishDir="$STAGE" \
      :app:publishApk) 9>&- || fail "the Gradle build failed"
  fi

  # ---- 5. Checks and VirusTotal ----
  [ -f "$STAGE/update.json" ] || fail "$STAGE/update.json not found"
  [ "$GITHUB_ONLY" = 1 ] || [ -f "$STAGE/VERSION.txt" ] || fail "$STAGE/VERSION.txt not found"
  python3 -I - "$STAGE/update.json" "$EXPECTED_VN" "$SHA" "${ABIS[@]}" <<'PY' || fail "$STAGE/update.json isn't a valid nightly manifest for this commit"
import json, re, sys
path, version, commit, abis = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
def need(ok, why):
    if not ok:
        sys.exit("  " + why)
d = json.load(open(path))
need(d.get("channel") == "nightly", 'channel must be "nightly"')
need(d.get("commit") == commit, "commit must be " + commit)
need(d.get("versionName") == version, "versionName must be " + version)
need(type(d.get("versionCode")) is int and d["versionCode"] > 0, "bad versionCode")
need(type(d.get("minSdk")) is int and d["minSdk"] > 0, "bad or missing minSdk")
apks = d.get("apks")
need(isinstance(apks, dict) and sorted(apks) == sorted(abis), "apks must list exactly: " + ", ".join(abis))
for abi in abis:
    a = apks[abi]
    need(isinstance(a, dict) and a.get("file") == "RemBrowse-%s.apk" % abi, abi + ": file must be RemBrowse-%s.apk" % abi)
    need(type(a.get("size")) is int and a["size"] > 0, abi + ": bad size")
    need(isinstance(a.get("sha256"), str) and re.fullmatch(r"[0-9a-f]{64}", a["sha256"]), abi + ": bad sha256")
PY
  local VERSION_NAME VERSION_CODE MIN_SDK
  VERSION_NAME="$(json_get "$STAGE/update.json" versionName)"
  VERSION_CODE="$(json_get "$STAGE/update.json" versionCode)"
  MIN_SDK="$(json_get "$STAGE/update.json" minSdk)"
  echo "==> Checking RemBrowse $VERSION_NAME (versionCode $VERSION_CODE, minSdk $MIN_SDK)"
  check_apks "$STAGE"

  if [ "$GITHUB_ONLY" = 0 ] && [ -f "$NIGHTLY/update.json" ]; then
    local live_code
    live_code="$(json_get "$NIGHTLY/update.json" versionCode 2>/dev/null || echo 0)"
    if [[ "$live_code" =~ ^[0-9]+$ ]] && [ "$VERSION_CODE" -lt "$live_code" ] && [ "$ALLOW_OLDER" = 0 ]; then
      fail "nightly/ has versionCode $live_code, newer than $VERSION_CODE (use --allow-older to publish anyway)"
    fi
  fi

  local VT_MD="$STAGE/virustotal.md"
  if [ "$GITHUB_ONLY" = 0 ] && [ "$SCAN" = 0 ]; then
    # Not scanned: a scan an earlier build left in the staging folder must not be published with it
    rm -f -- "$STAGE/virustotal.json" "$STAGE/virustotal.md"
  fi
  if [ "$GITHUB_ONLY" = 0 ] && [ "$SCAN" = 1 ]; then
    local vt_args=(--dir "$STAGE")
    [ "$DRY" = 1 ] && vt_args+=(--dry-run)
    [ "$ALLOW_DETECTIONS" = 1 ] && vt_args+=(--allow-detections)
    echo "==> VirusTotal scan$( [ "$DRY" = 1 ] && echo " (dry run: fixture numbers, no upload)")"
    bash "$ROOT/scripts/virustotal-scan.sh" "${vt_args[@]}" 9>&- \
      || fail "the VirusTotal scan failed or engines flagged a file (see above; --allow-detections publishes anyway)"
  fi
  # Whether this build has a scan: one just made, or (GitHub only) the one nightly/ serves
  local HAS_VT=0
  [ -f "$STAGE/virustotal.json" ] && HAS_VT=1
  # The live scan must be a real one even in a dry run ("0" below)
  [ "$HAS_VT" = 0 ] || python3 -I - "$STAGE/update.json" "$STAGE/virustotal.json" "$( [ "$GITHUB_ONLY" = 1 ] && echo 0 || echo "$DRY")" <<'PY' || fail "$STAGE/virustotal.json doesn't match this build"
import json, sys
rel, vt = (json.load(open(p)) for p in sys.argv[1:3])
def need(ok, why):
    if not ok:
        sys.exit("  " + why)
need(sys.argv[3] == "1" or not vt.get("dryRun"), "it is a dry-run fixture, not a real scan")
need(vt.get("versionName") == rel["versionName"], "versionName differs from update.json")
files = vt.get("files")
need(isinstance(files, dict) and sorted(files) == sorted(a["file"] for a in rel["apks"].values()), "files differ from update.json")
for a in rel["apks"].values():
    need(files[a["file"]].get("sha256") == a["sha256"], a["file"] + ": sha256 differs from update.json")
PY

  if [ "$HAS_VT" = 0 ]; then
    VT_MD=""
  elif [ "$GITHUB_ONLY" = 1 ]; then
    # nightly/ has no virustotal.md (it isn't served): the same block, from its virustotal.json
    mkdir -p "$WT/build"
    VT_MD="$WT/build/.nightly-virustotal.md"
    vt_markdown "$STAGE/virustotal.json" > "$VT_MD"
  fi

  # Release notes for GitHub: the commits since the stable version, then the scan
  local TITLE NOTES
  TITLE="Nightly $(date +%Y-%m-%d) ($VERSION_NAME)"
  NOTES="$(release_notes "$WT" "$TAG" "$SHA" "$RV" "$VERSION_NAME" "$VT_MD")"

  if [ "$DRY" = 1 ] && [ "$GITHUB_ONLY" = 1 ]; then
    echo "==> Dry run, GitHub only: nightly/ already serves $VERSION_NAME and is left as it is"
    echo "==> Dry run: would move tag nightly to $SHA, push refs/heads/next and refs/tags/nightly to $REMOTE,"
    echo "    and update the pre-release \"$TITLE\" with RemBrowse-nightly-arm64-v8a.apk, RemBrowse-nightly-x86_64.apk from nightly/"
    echo "---- release notes ----"
    printf '%s\n' "$NOTES"
    echo "-----------------------"
    echo "Dry run done: RemBrowse $VERSION_NAME would be published to GitHub only."
    return 0
  fi
  if [ "$DRY" = 1 ]; then
    echo "==> Dry run: would publish into $NIGHTLY:"
    local abi
    for abi in "${ABIS[@]}"; do echo "    $NIGHTLY/RemBrowse-$abi.apk"; done
    if [ "$HAS_VT" = 1 ]; then echo "    $NIGHTLY/virustotal.json"; else echo "    (no virustotal.json: not scanned; an older one is removed)"; fi
    echo "    $NIGHTLY/update.json  (last)"
    echo "==> Dry run: would move tag nightly to $SHA, push refs/heads/next and refs/tags/nightly to $REMOTE,"
    echo "    and update the pre-release \"$TITLE\" with RemBrowse-nightly-arm64-v8a.apk, RemBrowse-nightly-x86_64.apk"
    echo "---- release notes ----"
    printf '%s\n' "$NOTES"
    echo "-----------------------"
    echo "Dry run done: RemBrowse $VERSION_NAME would be published."
    return 0
  fi

  # ---- 6. Publish into nightly/ ----
  if [ "$GITHUB_ONLY" = 0 ]; then
    [ -d "$WWW" ] || fail "$WWW not found (the web root of deploy/site-host)"
    mkdir -p "$NIGHTLY"
    chmod 755 "$NIGHTLY"
    find "${NIGHTLY:?}" -maxdepth 1 -name '.publish-*' -exec rm -rf -- {} +
    # Staged in a hidden folder inside nightly/ (same file system, so going live is a rename; nginx
    # never serves dot paths) and checked again there: what is checked is exactly what goes live
    PSTAGE="$(mktemp -d "$NIGHTLY/.publish-stage.XXXXXX")"
    trap 'if [ -n "${PSTAGE:-}" ] && [ -d "$PSTAGE" ]; then rm -rf -- "$PSTAGE"; fi' EXIT
    local f
    local files=(update.json "RemBrowse-${ABIS[0]}.apk" "RemBrowse-${ABIS[1]}.apk")
    [ "$HAS_VT" = 1 ] && files+=(virustotal.json)
    for f in "${files[@]}"; do
      cp "$STAGE/$f" "$PSTAGE/$f"
    done
    for abi in "${ABIS[@]}"; do
      f="RemBrowse-$abi.apk"
      [ "$(stat -c %s "$PSTAGE/$f")" = "$(json_get "$PSTAGE/update.json" apks "$abi" size)" ] \
        && [ "$(sha256sum "$PSTAGE/$f" | cut -d' ' -f1)" = "$(json_get "$PSTAGE/update.json" apks "$abi" sha256)" ] \
        || fail "$f changed while it was copied"
    done
    chmod 755 "$PSTAGE"
    chmod 644 "$PSTAGE"/*
    if [ -f "$NIGHTLY/update.json" ] && [ "$ALLOW_OLDER" = 0 ]; then
      live_code="$(json_get "$NIGHTLY/update.json" versionCode 2>/dev/null || echo 0)"
      if [[ "$live_code" =~ ^[0-9]+$ ]] && [ "$VERSION_CODE" -lt "$live_code" ]; then
        fail "nightly/ now has versionCode $live_code, newer than $VERSION_CODE"
      fi
    fi
    echo "==> Switching nightly/ to $VERSION_NAME: the APKs, then virustotal.json, then update.json"
    for abi in "${ABIS[@]}"; do
      mv -f "$PSTAGE/RemBrowse-$abi.apk" "$NIGHTLY/RemBrowse-$abi.apk"
    done
    if [ "$HAS_VT" = 1 ]; then
      mv -f "$PSTAGE/virustotal.json" "$NIGHTLY/virustotal.json"
    else
      # An older build's scan would describe other files
      rm -f -- "$NIGHTLY/virustotal.json"
    fi
    mv -f "$PSTAGE/update.json" "$NIGHTLY/update.json"
    rmdir "$PSTAGE"
    PSTAGE=""

    if command -v curl > /dev/null && curl -fsS -o /dev/null --max-time 5 "${CHECK_URL}healthz" 2>/dev/null; then
      local served
      served="$(curl -fsS --max-time 10 "${CHECK_URL}nightly/update.json?t=$(date +%s)")" || fail "nightly/update.json isn't served"
      [ "$served" = "$(cat "$NIGHTLY/update.json")" ] || fail "the served nightly/update.json differs from the published one"
      echo "==> Served correctly at ${CHECK_URL}nightly/"
    else
      echo "==> Not checked: nothing answers at ${CHECK_URL} (is deploy/site-host running?)"
    fi
  fi

  # ---- 7. GitHub pre-release ----
  echo "==> GitHub: tag nightly -> ${SHA:0:12}, pushing branch and tag"
  git -C "$WT" tag -f nightly "$SHA" > /dev/null
  git -C "$WT" push -q "$REMOTE" "refs/heads/next:refs/heads/next" || fail "pushing branch next failed (has $REMOTE's next moved?)"
  git -C "$WT" push -q --force "$REMOTE" "refs/tags/nightly:refs/tags/nightly" || fail "pushing tag nightly failed"

  local REL
  REL="$(mktemp -d "$WT/build/.nightly-release.XXXXXX")"
  # The path is put in the trap now: REL is local, and gone by the time the script exits
  trap "rm -rf -- $(printf '%q' "$REL")" EXIT
  printf '%s\n' "$NOTES" > "$REL/notes.md"
  for abi in "${ABIS[@]}"; do
    cp "$NIGHTLY/RemBrowse-$abi.apk" "$REL/RemBrowse-nightly-$abi.apk"
  done
  local assets=("$REL/RemBrowse-nightly-${ABIS[0]}.apk" "$REL/RemBrowse-nightly-${ABIS[1]}.apk")
  if (cd "$WT" && gh release view nightly --json tagName > /dev/null 2>&1); then
    (cd "$WT" && gh release upload nightly "${assets[@]}" --clobber) || fail "uploading the APKs to the nightly release failed"
    (cd "$WT" && gh release edit nightly --title "$TITLE" --notes-file "$REL/notes.md" --prerelease --latest=false > /dev/null) \
      || fail "updating the nightly release failed"
  else
    (cd "$WT" && gh release create nightly --verify-tag --prerelease --latest=false \
      --title "$TITLE" --notes-file "$REL/notes.md" "${assets[@]}" > /dev/null) || fail "creating the nightly release failed"
  fi
  [ "$(cd "$WT" && gh release view nightly --json isPrerelease --jq .isPrerelease)" = true ] \
    || fail "the nightly release is not marked as a pre-release: fix it on GitHub now"
  [ "$(cd "$WT" && gh api 'repos/{owner}/{repo}/releases/latest' --jq .tag_name 2>/dev/null || true)" != nightly ] \
    || fail "the nightly release is marked Latest: fix it on GitHub now"

  echo "Done: RemBrowse $VERSION_NAME is published to nightly/ and the GitHub pre-release."
}

fail() { echo "publish-nightly: $*" >&2; exit 1; }

# In a dry run (which may use dummy APKs) a failed APK check is reported and the run goes on
soft_fail() {
  if [ "${DRY:-0}" = 1 ]; then echo "    dry run, would stop here: $*" >&2; else fail "$*"; fi
}

# A value from a JSON file, read with Python's own parser (python3 -I: ignores the environment
# and the current folder)
json_get() {
  python3 -I -c 'import json,sys; d=json.load(open(sys.argv[1]));
for k in sys.argv[2:]: d=d[k]
print(d)' "$@"
}

# A full ref for a branch name (never a tag of the same name)
resolve_branch() {
  local repo="$1" name="$2"
  if git -C "$repo" show-ref --verify --quiet "refs/heads/$name"; then echo "refs/heads/$name"
  elif git -C "$repo" show-ref --verify --quiet "refs/remotes/$name"; then echo "refs/remotes/$name"
  else fail "no branch $name (local, or remote as origin/<name>)"
  fi
}

# Each APK matches update.json's size and SHA-256, is this app at its version and minSdk with only
# its own processor's engine, and is signed with the RemBrowse key only (as publish-to-site.sh checks)
check_apks() {
  local dir="$1" abi file apk badging first_line certs signers digest
  local tools="${ANDROID_HOME:-$HOME/android-sdk}/build-tools/35.0.0"
  for abi in "${ABIS[@]}"; do
    file="RemBrowse-$abi.apk"
    apk="$dir/$file"
    [ -f "$apk" ] || fail "$apk not found"
    [ "$(stat -c %s "$apk")" = "$(json_get "$dir/update.json" apks "$abi" size)" ] || fail "$file: size differs from update.json"
    [ "$(sha256sum "$apk" | cut -d' ' -f1)" = "$(json_get "$dir/update.json" apks "$abi" sha256)" ] \
      || fail "$file: SHA-256 differs from update.json"
    if [ ! -x "$tools/aapt2" ] || [ ! -x "$tools/apksigner" ]; then
      soft_fail "apksigner or aapt2 not found in $tools"; continue
    fi
    if ! badging="$("$tools/aapt2" dump badging "$apk" 2>/dev/null)"; then
      soft_fail "$file: aapt2 couldn't read it"; continue
    fi
    first_line="${badging%%$'\n'*}"
    [[ "$first_line" == "package: name='$PACKAGE' versionCode='$VERSION_CODE' versionName='$VERSION_NAME' "* ]] \
      || soft_fail "$file is not $PACKAGE $VERSION_NAME ($VERSION_CODE)"
    grep -qxF "minSdkVersion:'$MIN_SDK'" <<< "$badging" || soft_fail "$file: minSdk differs from update.json ($MIN_SDK)"
    grep -qxF "native-code: '$abi'" <<< "$badging" || soft_fail "$file doesn't contain exactly the $abi engine"
    certs="$("$tools/apksigner" verify --print-certs "$apk" 2>&1)" || { soft_fail "$file: signature doesn't verify"; continue; }
    signers="$(grep -c 'certificate SHA-256 digest:' <<< "$certs" || true)"
    digest="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$certs")"
    [ "$signers" = 1 ] && [ "$digest" = "$CERT_SHA256" ] || soft_fail "$file is not signed with the RemBrowse key only"
    echo "    $file: $(stat -c %s "$apk") bytes, $abi, checked"
  done
}

# The newest local tag vX.Y.Z above the version $2, compared number by number (v0.16.10 is above
# v0.16.9), or nothing
newer_release_tag() {
  local repo="$1" rv="$2" t newest="" best
  local -a cur parts
  IFS=. read -r -a best <<< "$rv"
  while IFS= read -r t; do
    [[ "$t" =~ ^v([0-9]{1,9})\.([0-9]{1,9})\.([0-9]{1,9})$ ]] || continue
    parts=("${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}" "${BASH_REMATCH[3]}")
    cur=("${best[@]}")
    if (( 10#${parts[0]} > 10#${cur[0]} )) \
      || (( 10#${parts[0]} == 10#${cur[0]} && 10#${parts[1]} > 10#${cur[1]} )) \
      || (( 10#${parts[0]} == 10#${cur[0]} && 10#${parts[1]} == 10#${cur[1]} && 10#${parts[2]} > 10#${cur[2]} )); then
      newest="$t"
      best=("${parts[@]}")
    fi
  done < <(git -C "$repo" tag --list 'v*')
  printf '%s' "$newest"
}

# Branch next is public once pushed: stop if a commit since the stable tag carries, in its message,
# author or committer, trailers and names that must not reach the public repo
public_repo_guard() {
  local repo="$1" tag="$2" sha="$3" hits
  hits="$(git -C "$repo" log --format='@@%h%n%an <%ae>%n%cn <%ce>%n%B' "refs/tags/$tag..$sha" \
    | awk '/^@@/ { c = substr($0, 3); next }
           tolower($0) ~ /co-authored-by|claude|anthropic|mrremking/ { print c ": " $0 }')"
  if [ -n "$hits" ]; then
    printf '%s\n' "$hits" | sed 's/^/    /' >&2
    fail "commits since $tag have text that must not reach the public repo (above): rewrite them before publishing"
  fi
}

# Exit 0 if origin's tag nightly is at commit $2 and the nightly pre-release has, as a pre-release,
# this version's title and both APKs at the sizes in update.json $3. Otherwise prints what differs.
github_current() {
  local repo="$1" sha="$2" manifest="$3" refs remote_sha release
  refs="$(git -C "$repo" ls-remote "$REMOTE" refs/tags/nightly 'refs/tags/nightly^{}' 2>/dev/null)" \
    || { echo "$REMOTE couldn't be read"; return 1; }
  # An annotated tag's commit is on its ^{} line, listed after the tag itself
  remote_sha="$(printf '%s\n' "$refs" | tail -n1 | cut -f1)"
  [ "$remote_sha" = "$sha" ] || { echo "$REMOTE's tag nightly is at ${remote_sha:-nothing}"; return 1; }
  release="$(cd "$repo" && gh release view nightly --json isPrerelease,name,assets 2>/dev/null)" \
    || { echo "the nightly pre-release couldn't be read"; return 1; }
  python3 -I - "$manifest" "$release" "${ABIS[@]}" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
r = json.loads(sys.argv[2])
def need(ok, why):
    if not ok:
        print(why)
        sys.exit(1)
need(r.get("isPrerelease") is True, "the nightly release isn't a pre-release")
need("(%s)" % d["versionName"] in (r.get("name") or ""), "the nightly pre-release isn't titled for " + d["versionName"])
assets = {a.get("name"): a for a in r.get("assets") or []}
for abi in sys.argv[3:]:
    name = "RemBrowse-nightly-%s.apk" % abi
    a = assets.get(name)
    need(a is not None, "the nightly pre-release has no " + name)
    need(a.get("size") == d["apks"][abi]["size"], "the nightly pre-release's " + name + " isn't this build's")
    digest = a.get("digest")
    need(not digest or digest == "sha256:" + d["apks"][abi]["sha256"], "the nightly pre-release's " + name + " isn't this build's")
PY
}

# The release notes' scan block, from a virustotal.json, as scripts/virustotal-scan.sh writes it
vt_markdown() {
  python3 -I - "$1" <<'PY'
import json, sys
vt = json.load(open(sys.argv[1]))
lines = ["- %s: %d of %d engines flagged it ([report](%s))"
         % (n, v["malicious"] + v["suspicious"], v["engines"], v["url"]) for n, v in vt["files"].items()]
print("**VirusTotal scan**\n\n" + "\n".join(lines))
PY
}

release_notes() {
  local wt="$1" tag="$2" sha="$3" rv="$4" vn="$5" vt_md="$6"
  cat <<EOF
**Nightly build, for testing.** Built automatically from branch \`next\` at commit $sha. It hasn't been tried on a device. It installs over RemBrowse $rv and keeps your tabs and settings. Version shows as \`$vn\`.

### Commits since $rv
$(git -C "$wt" log --no-merges --format='* %s' "refs/tags/$tag..$sha")

### Downloads
* \`RemBrowse-nightly-arm64-v8a.apk\`: phones, tablets and most Android laptops
* \`RemBrowse-nightly-x86_64.apk\`: emulators and x86 devices

$(if [ -n "$vt_md" ]; then cat "$vt_md"; else echo "Nightly builds aren't scanned on VirusTotal; stable releases are."; fi)
EOF
}

main "$@"
exit
