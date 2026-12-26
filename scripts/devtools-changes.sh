#!/usr/bin/env bash
# RemBrowse's changes to Mozilla's developer tools (app/devtools/changes), as commits to work on.
#
#   bash scripts/devtools-changes.sh open <folder>     a git repository in a new folder: Mozilla's
#                                                      files, then a commit for each patch
#   bash scripts/devtools-changes.sh update <folder>   after an engine update: puts the commits on
#                                                      top of the new version's files
#   bash scripts/devtools-changes.sh save <folder>     writes the commits back as the patches
#
# Run ./gradlew :app:unpackFirefoxTools :app:mergeDebugAssets before the first two: it fetches what they
# read. A commit's message is the text on top of its patch, and its last line, "Patch: 03-private-pages",
# the patch's name. To change a patch, change its commit (git commit --fixup, git rebase -i --autosquash
# mozilla). For an engine update: open with the old version, set the new one in app/build.gradle.kts, run
# Gradle as above, update, settle what git can't, save.
set -euo pipefail

usage() { sed -n '2,/^set /p' "$0" | sed '$d; s/^# \{0,1\}//' >&2; exit 2; }
fail() { echo "$1" >&2; exit 1; }
[[ $# -eq 2 && $1 =~ ^(open|update|save)$ ]] || usage
folder=$(realpath -m -- "$2")
cd "$(dirname "$0")/.."
changes=$PWD/app/devtools/changes

# Finds the files of the versions in app/build.gradle.kts. Before anything changes: without them nothing may
find_versions() {
  firefox=$(sed -nE 's/^val firefoxVersion = "(.*)"$/\1/p' app/build.gradle.kts)
  engine=$(sed -nE 's/.*"org\.mozilla\.geckoview:geckoview:([^"]+)".*/\1/p' app/build.gradle.kts)
  tools=app/build/intermediates/firefox-tools/firefox-$firefox.jar
  local caches=${GRADLE_USER_HOME:-$HOME/.gradle}/caches
  aar=$(find "$caches" -name "geckoview-$engine.aar" -print -quit)
  [ -f "$tools" ] || fail "The tools of Firefox $firefox aren't there ($tools). Run ./gradlew :app:unpackFirefoxTools first."
  [ -n "$aar" ] || fail "GeckoView $engine isn't in $caches. Run ./gradlew :app:mergeDebugAssets first."
}

# Fills the folder with those files and commits them as "mozilla"
mozilla() {
  find "$folder" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -r {} +
  unzip -q "$tools" -d "$folder"
  # Of what both have, the engine's own is in the app
  unzip -p "$aar" assets/omni.ja > "$folder/.git/omni.ja"
  sed -n 's/^+++ b\///p' "$changes"/*.patch | sort -u > "$folder/.git/changed"
  unzip -qo "$folder/.git/omni.ja" 'chrome/devtools/*' -d "$folder"
  while read -r file; do
    if [ ! -f "$folder/$file" ]; then unzip -qo "$folder/.git/omni.ja" "$file" -d "$folder"; fi
  done < "$folder/.git/changed"
  git -C "$folder" add -Af
  git -C "$folder" commit -q --allow-empty -m "Firefox $firefox, GeckoView $engine"
}

# Only a folder that "open" made, with everything committed and no rebase half done
check_folder() {
  [ "$(git -C "$folder" symbolic-ref -q --short HEAD)" = changes ] && git -C "$folder" rev-parse -q --verify mozilla > /dev/null ||
    fail "$folder isn't on its branch \"changes\". If a rebase is under way there, finish it first (git status says how)."
  [ -z "$(git -C "$folder" status --porcelain)" ] || fail "Commit what you have changed in $folder first."
}

case $1 in
  open)
    [ ! -e "$folder" ] || fail "$folder is there already."
    find_versions
    git init -q -b changes "$folder"
    # Only this repository's, which is thrown away after use
    git -C "$folder" config user.name rembrowse
    git -C "$folder" config user.email rembrowse@example.invalid
    git -C "$folder" config core.autocrlf false
    mozilla
    git -C "$folder" tag mozilla
    for patch in "$changes"/*.patch; do
      git -C "$folder" apply --index "$patch" || fail "$(basename "$patch") doesn't fit this version: see \"update\"."
      { sed '/^diff --git /,$d' "$patch"; echo "Patch: $(basename "$patch" .patch)"; } | git -C "$folder" commit -q -F -
    done
    git -C "$folder" log --oneline mozilla.. | cat
    ;;
  update)
    check_folder
    find_versions
    old=$(git -C "$folder" rev-parse mozilla)
    git -C "$folder" switch -q --detach mozilla
    mozilla
    git -C "$folder" tag -f mozilla > /dev/null
    git -C "$folder" switch -q changes
    git -C "$folder" rebase --onto mozilla "$old"
    ;;
  save)
    check_folder
    commits=$(git -C "$folder" rev-list --reverse mozilla..changes)
    [ -n "$commits" ] || fail "$folder has no commits of its own: nothing to save."
    new=$(mktemp -d)
    trap 'rm -r "$new"' EXIT
    for commit in $commits; do
      message=$(git -C "$folder" show -s --format=%B "$commit")
      name=$(sed -n 's/^Patch: //p' <<< "$message")
      [[ $name =~ ^[0-9]+-[a-z0-9-]+$ && ! -e $new/$name.patch ]] ||
        fail "Which patch is this? Its message needs a last line of its own like \"Patch: 03-private-pages\": ${message%%$'\n'*}"
      {
        sed '/^Patch: /d' <<< "$message" | sed -e :a -e '/^\n*$/{$d;N;ba' -e '}'
        echo
        git -C "$folder" show --format= --no-renames -U3 "$commit" | grep -v '^index '
      } > "$new/$name.patch"
    done
    for patch in "$changes"/*.patch; do
      [ -e "$new/$(basename "$patch")" ] ||
        fail "$folder has no commit for $(basename "$patch"). If the patch isn't needed any more, delete it yourself first."
    done
    cp "$new"/*.patch "$changes/"
    wc -l "$changes"/*.patch
    ;;
esac
