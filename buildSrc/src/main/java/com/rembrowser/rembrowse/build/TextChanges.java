package com.rembrowser.rembrowse.build;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The changes RemBrowse makes to Mozilla's files, kept as patches ({@code diff -u}) under
 * app/devtools/changes. They are applied more strictly than the patch command does it: the lines a
 * change replaces, with the lines around them, must be in the file exactly once, wherever that is.
 * So the line numbers after {@code @@} aren't used, and an engine update that moves the code is no
 * trouble, while one that rewrites it stops the build instead of shipping unchanged or half
 * changed.
 */
public final class TextChanges {

    /** One place that changes: whole lines, each ending in a line break. */
    private static final class Change {
        final String patch;
        final String path;
        final String place;
        final StringBuilder before = new StringBuilder();
        final StringBuilder after = new StringBuilder();

        Change(String patch, String path, String place) {
            this.patch = patch;
            this.path = path;
            this.place = place;
        }
    }

    private final List<Change> changes = new ArrayList<>();

    /** Adds the changes of one patch file; whatever stands before the first file in it is a note. */
    public TextChanges add(String patch, String text) {
        String path = null;
        Change change = null;
        int before = changes.size();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String next = i + 1 < lines.length ? lines[i + 1] : "";
            if (line.startsWith("--- a/") && next.startsWith("+++ b/")) {
                path = line.substring(6).trim();
                if (!next.substring(6).trim().equals(path)) {
                    throw new IllegalStateException(patch + " renames " + path + ", which isn't supported");
                }
                change = null;
                i++;
            } else if (path != null && line.startsWith("@@")) {
                change = new Change(patch, path, line);
                changes.add(change);
            } else if (line.startsWith("diff ") || line.startsWith("index ")) {
                change = null;
            } else if (change != null && !(line.isEmpty() && i == lines.length - 1)) {
                add(change, line);
            }
        }
        if (changes.size() == before) {
            throw new IllegalStateException(patch + " changes no file");
        }
        return this;
    }

    private static void add(Change change, String line) {
        // An editor that strips spaces at the end of a line leaves nothing of an empty line's mark
        char mark = line.isEmpty() ? ' ' : line.charAt(0);
        String rest = line.isEmpty() ? "" : line.substring(1);
        switch (mark) {
            case ' ' -> {
                change.before.append(rest).append('\n');
                change.after.append(rest).append('\n');
            }
            case '-' -> change.before.append(rest).append('\n');
            case '+' -> change.after.append(rest).append('\n');
            default -> throw new IllegalStateException(change.patch + ": can't read \"" + line + "\"");
        }
    }

    /** The files that change, by their path in the engine's archive. */
    public Set<String> paths() {
        Set<String> paths = new LinkedHashSet<>();
        for (Change change : changes) paths.add(change.path);
        return paths;
    }

    /** The text of the file at {@code path} with all its changes made, in the order they were added. */
    public String apply(String path, String text) {
        for (Change change : changes) {
            if (!change.path.equals(path)) continue;
            String before = change.before.toString();
            String after = change.after.toString();
            if (before.isEmpty() || before.equals(after)) {
                throw new IllegalStateException(change.patch + " changes nothing in " + path + " at " + change.place);
            }
            int found = 0;
            int at = -1;
            for (int i = text.indexOf(before); i >= 0; i = text.indexOf(before, i + 1)) {
                if (i == 0 || text.charAt(i - 1) == '\n') {
                    found++;
                    at = i;
                }
            }
            if (found != 1) {
                throw new IllegalStateException(
                        "app/devtools/changes/" + change.patch + " expects these lines once in " + path
                                + " but they are there " + (found == 0 ? "not at all" : found + " times")
                                + ". Mozilla's code changed: review the change.\n" + change.place + "\n" + before);
            }
            text = text.substring(0, at) + after + text.substring(at + before.length());
        }
        return text;
    }
}
