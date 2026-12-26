package com.rembrowser.rembrowse.build;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Works out which files give the engine the window of Firefox's developer tools. GeckoView has the
 * half of the tools that looks into a page, for debugging from a computer over a cable, but not the
 * half that shows it. That one is taken from the Firefox release made from the same source.
 *
 * <p>What is packed, what isn't and what is changed is written down in app/devtools (see its
 * README). Every line there must still fit the files, so an engine update can't leave one behind
 * unnoticed.
 */
public final class DevToolsClient {

    /** Names the build and the source it was made from, in the engine's archive and in Firefox's. */
    public static final String CONSTANTS = "modules/AppConstants.sys.mjs";

    /** The tools' own settings, with Firefox's defaults (see {@link #defaults}). */
    public static final String DEFAULTS = "chrome/devtools/modules/devtools/client/rembrowse/defaults.js";

    private static final List<String> TOOLS = List.of(
            "chrome/devtools/", "chrome/en-US/locale/en-US/devtools/", "localization/en-US/devtools/");

    /** Where Firefox sets them. One, without which the console answers nothing, is with its branding. */
    private static final List<String> SETTINGS = List.of("defaults/preferences/firefox.js",
            "defaults/preferences/firefox-branding.js", "defaults/preferences/debugger.js");

    private DevToolsClient() {
    }

    /** Whether an entry of Firefox's archives may be needed: the build keeps these and no others. */
    public static boolean mayBeNeeded(String name) {
        return TOOLS.stream().anyMatch(name::startsWith) || name.startsWith("chrome/toolkit/")
                || name.startsWith("defaults/settings/main/devtools-")
                || SETTINGS.contains(name) || name.equals(CONSTANTS);
    }

    /** The content of app/devtools. */
    public static final class Recipe {
        /** Files outside the tools' own folders that they use and the engine lacks; behind "as", the place they get. */
        final Map<String, String> alsoPacked;
        /** Files (or, ending in a slash, folders) that aren't packed. */
        final Map<String, String> leftOut;
        /** Mozilla's files that RemBrowse has its own version of, with the SHA-256 of Mozilla's. */
        final Map<String, String> replaced;
        final TextChanges changes;
        final Map<String, byte[]> own;

        /** Each list has a path a line, and behind it a note, another place or the SHA-256; # starts a comment. */
        public Recipe(String alsoPacked, String leftOut, String replaced, TextChanges changes, Map<String, byte[]> own) {
            this.alsoPacked = list(alsoPacked);
            this.leftOut = list(leftOut);
            this.replaced = list(replaced);
            this.changes = changes;
            this.own = own;
        }

        private static Map<String, String> list(String text) {
            Map<String, String> lines = new LinkedHashMap<>();
            for (String line : text.split("\n")) {
                String entry = line.replaceFirst("#.*", "").trim();
                if (entry.isEmpty()) continue;
                String[] parts = entry.split("\\s+", 2);
                if (lines.put(parts[0], parts.length > 1 ? parts[1] : "") != null) {
                    throw new IllegalStateException("app/devtools lists " + parts[0] + " twice");
                }
            }
            return lines;
        }
    }

    /** What happens to the engine's archive. */
    public static final class Result {
        /** Files it lacks. */
        public final SortedMap<String, byte[]> added = new TreeMap<>();
        /** Files of its own that get another content. */
        public final SortedMap<String, byte[]> changed = new TreeMap<>();
    }

    /**
     * @param firefox the files of the Firefox release that {@link #mayBeNeeded}
     * @param engine  the names in the engine's archive
     * @param read    gives the content of a file of the engine's archive
     * @param otherBuild the build id of the Firefox release if it is knowingly another than the engine's, else empty
     */
    public static Result build(Map<String, byte[]> firefox, Set<String> engine, Function<String, byte[]> read,
                               Recipe recipe, String otherBuild) {
        checkSameBuild(firefox, engine, read, otherBuild);
        Result result = new Result();
        pack(firefox, engine, recipe, result.added);
        replace(engine, read, recipe, result);
        result.added.put(DEFAULTS, bytes(defaults(SETTINGS.stream().map(name -> text(firefox.get(name))).toArray(String[]::new))));
        for (String path : recipe.changes.paths()) {
            if (engine.contains(path)) {
                result.changed.put(path, bytes(recipe.changes.apply(path, text(read.apply(path)))));
            } else if (result.added.containsKey(path) && !recipe.own.containsKey(path)) {
                result.added.put(path, bytes(recipe.changes.apply(path, text(result.added.get(path)))));
            } else {
                throw new IllegalStateException("app/devtools/changes changes " + path + ", which isn't packed or is RemBrowse's own");
            }
        }
        checkNothingIsMissed(result, firefox, engine, recipe);
        return result;
    }

    /**
     * Neither a patch or file that got lost nor one that got in by mistake, as an editor's copy
     * does, shows in what is built. So app/devtools/files.txt lists them all.
     *
     * @param list  the content of files.txt
     * @param found the paths in app/devtools of every file in its folders
     */
    public static void checkFiles(String list, Set<String> found) {
        Set<String> listed = Recipe.list(list).keySet();
        Set<String> lost = new TreeSet<>(listed);
        lost.removeAll(found);
        Set<String> stray = new TreeSet<>(found);
        stray.removeAll(listed);
        if (!lost.isEmpty() || !stray.isEmpty()) {
            throw new IllegalStateException("app/devtools doesn't have the files that its files.txt lists."
                    + (lost.isEmpty() ? "" : " Missing: " + String.join(", ", lost) + ".")
                    + (stray.isEmpty() ? "" : " Not in the list: " + String.join(", ", stray) + ".")
                    + " Bring back what is lost and remove what isn't meant to be there, or change the list with them.");
        }
    }

    /**
     * The two halves of the tools speak a protocol that changes from one Firefox to the next
     * without a version number, so they must come from the same build. Where Mozilla released a
     * GeckoView alone, no Firefox has its build id: then another serves that is named in
     * app/build.gradle.kts, if the engine's half of the tools is the same in both to the last byte.
     */
    private static void checkSameBuild(Map<String, byte[]> firefox, Set<String> engine, Function<String, byte[]> read, String otherBuild) {
        String ours = text(read.apply(CONSTANTS));
        String theirs = text(firefox.get(CONSTANTS));
        String build = constant(theirs, "MOZ_BUILDID");
        String different = null;
        for (String constant : List.of("MOZ_BUILDID", "SOURCE_REVISION_URL")) {
            if (different == null && !constant(ours, constant).equals(constant(theirs, constant))) {
                different = constant + " is " + constant(theirs, constant) + " in the Firefox release and "
                        + constant(ours, constant) + " in GeckoView";
            }
        }
        if (different == null) {
            if (!otherBuild.isEmpty()) {
                throw new IllegalStateException("The Firefox release and GeckoView are the same build: set"
                        + " otherFirefoxBuild in app/build.gradle.kts back to \"\".");
            }
            return;
        }
        if (!build.equals(otherBuild)) {
            throw new IllegalStateException("The developer tools don't fit the engine: " + different
                    + ". Set firefoxVersion and firefoxSha256 in app/build.gradle.kts to the release GeckoView was"
                    + " built with. If there is none, see docs/BUILD_AND_TEST_GUIDE.md, \"Updating the engine\".");
        }
        List<String> others = new ArrayList<>();
        int same = 0;
        for (String path : new TreeSet<>(engine)) {
            if (path.endsWith("/") || TOOLS.stream().noneMatch(path::startsWith)) continue;
            byte[] content = firefox.get(path);
            if (content == null) {
                others.add(path + " (Firefox doesn't have it)");
            } else if (Arrays.equals(content, read.apply(path))) {
                same++;
            } else {
                others.add(path);
            }
        }
        if (!others.isEmpty() || same == 0) {
            throw new IllegalStateException("Firefox's build " + build + " can't stand in for the engine's: "
                    + others.size() + " of the engine's " + (others.size() + same) + " files of the tools are others there."
                    + " Try the Firefox release before or after it.\n" + String.join("\n", others));
        }
    }

    private static String constant(String constants, String name) {
        Matcher matcher = Pattern.compile("\\b" + name + ":\\s*\"([^\"]+)\"").matcher(constants);
        if (!matcher.find()) {
            throw new IllegalStateException(CONSTANTS + " has no " + name + ": the check that the tools fit the engine needs another look");
        }
        return matcher.group(1);
    }

    private static void pack(Map<String, byte[]> firefox, Set<String> engine, Recipe recipe, Map<String, byte[]> added) {
        Set<String> unused = new TreeSet<>(recipe.leftOut.keySet());
        for (Map.Entry<String, byte[]> file : firefox.entrySet()) {
            String path = file.getKey();
            if (engine.contains(path) || TOOLS.stream().noneMatch(path::startsWith)) continue;
            String rule = ruleFor(path, recipe.leftOut.keySet());
            if (rule == null) {
                added.put(path, file.getValue());
            } else {
                unused.remove(rule);
            }
        }
        if (!unused.isEmpty()) {
            throw new IllegalStateException("app/devtools/left-out.txt names files that Firefox doesn't have, or the engine has itself: " + unused);
        }
        recipe.alsoPacked.forEach((path, note) -> {
            byte[] content = firefox.get(path);
            String place = note.startsWith("as ") ? note.substring(3).trim() : path;
            String problem = content == null ? "Firefox doesn't have it"
                    : engine.contains(place) || added.containsKey(place) ? "there is a " + place + " already"
                    // It reads the settings there at every start, and once a day asks Mozilla's servers for changes to every list
                    : place.startsWith("defaults/") ? "it needs another place: the engine uses all in defaults/, with or without the tools"
                    : null;
            if (problem != null) {
                throw new IllegalStateException("app/devtools/also-packed.txt names " + path + ", but " + problem);
            }
            added.put(place, content);
        });
    }

    private static String ruleFor(String path, Set<String> rules) {
        if (rules.contains(path)) return path;
        for (int slash = path.lastIndexOf('/'); slash > 0; slash = path.lastIndexOf('/', slash - 1)) {
            String folder = path.substring(0, slash + 1);
            if (rules.contains(folder)) return folder;
        }
        return null;
    }

    /** Puts RemBrowse's own files in. One that stands in for a file of Mozilla's says which version of it. */
    private static void replace(Set<String> engine, Function<String, byte[]> read, Recipe recipe, Result result) {
        for (String path : recipe.replaced.keySet()) {
            if (!recipe.own.containsKey(path)) {
                throw new IllegalStateException("app/devtools/replaced.txt names " + path + ", which app/devtools/own doesn't have");
            }
        }
        for (Map.Entry<String, byte[]> file : recipe.own.entrySet()) {
            String path = file.getKey();
            byte[] theirs = engine.contains(path) ? read.apply(path) : result.added.get(path);
            String expected = recipe.replaced.get(path);
            String found = theirs == null ? null : sha256(theirs);
            if (expected == null ? found != null : !expected.equals(found)) {
                throw new IllegalStateException(
                        "app/devtools/own has its own " + path + (found == null
                                ? ", but Mozilla's is gone: is it still needed?"
                                : ". Mozilla's is " + (expected == null ? "there too" : "another one now")
                                + ": compare the two, and put its SHA-256 (" + found + ") in app/devtools/replaced.txt"));
            }
            (engine.contains(path) ? result.changed : result.added).put(path, file.getValue());
        }
    }

    private static final Pattern SETTING = Pattern.compile(
            "^[ \\t]*(?:sticky_)?pref\\(\\s*(\"devtools\\.[^\"]+\")\\s*,\\s*"
                    + "(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|-?\\d+|true|false)\\s*\\)\\s*;", Pattern.MULTILINE);

    private static final Pattern SETTING_START =
            Pattern.compile("^[ \\t]*(?:sticky_)?pref\\(\\s*\"devtools\\.", Pattern.MULTILINE);

    /**
     * Firefox's defaults for the tools' settings, as a module the tools read when they open. In
     * the engine's own list of defaults they would be read at every start of the app.
     */
    static String defaults(String... settings) {
        TreeMap<String, String> values = new TreeMap<>();
        for (String text : settings) {
            int count = 0;
            for (Matcher matcher = SETTING.matcher(text); matcher.find(); count++) {
                values.put(matcher.group(1), matcher.group(2));
            }
            long expected = SETTING_START.matcher(text).results().count();
            if (count != expected || count == 0) {
                throw new IllegalStateException("Read " + count + " of the tools' " + expected + " settings: their form changed");
            }
        }
        StringBuilder module = new StringBuilder("/* Made by the build from Firefox's defaults for the developer tools. */\n\nmodule.exports = {\n");
        values.forEach((name, value) -> module.append("  ").append(name).append(": ").append(value).append(",\n"));
        return module.append("};\n").toString();
    }

    private static final Pattern ADDRESS = Pattern.compile(
            "(?:resource|chrome)://(?:devtools|devtools-startup)/[A-Za-z0-9_./-]*[A-Za-z0-9_-]\\.(?:sys\\.mjs|js|mjs|css|html|xhtml|svg|png|wasm|properties)\\b"
                    + "|\\bdevtools/(?:client|shared)/[A-Za-z0-9_./-]+\\.(?:properties|ftl)\\b");

    /**
     * A file that is left out must not be named by one that is packed: the tools would fail at the
     * moment they need it. Where the naming code can't be reached, left-out.txt says so behind the
     * file's path, as "named by" and the end of the naming files' paths.
     */
    private static void checkNothingIsMissed(Result result, Map<String, byte[]> firefox, Set<String> engine, Recipe recipe) {
        List<String> missed = new ArrayList<>();
        Map<String, byte[]> files = new TreeMap<>(result.added);
        files.putAll(result.changed);
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (!file.getKey().matches(".*\\.(?:js|mjs|css|html|xhtml)")) continue;
            Matcher matcher = ADDRESS.matcher(text(file.getValue()));
            while (matcher.find()) {
                String path = path(matcher.group());
                if (!firefox.containsKey(path) || engine.contains(path) || result.added.containsKey(path)) continue;
                String note = recipe.leftOut.get(ruleFor(path, recipe.leftOut.keySet()));
                boolean known = note != null && note.startsWith("named by ")
                        && List.of(note.substring(9).split("[,\\s]+")).stream().anyMatch(file.getKey()::endsWith);
                String line = file.getKey() + " names " + path;
                if (!known && !missed.contains(line)) missed.add(line);
            }
        }
        if (!missed.isEmpty()) {
            throw new IllegalStateException("Files that app/devtools/left-out.txt leaves out are still used:\n" + String.join("\n", missed));
        }
    }

    private static String path(String address) {
        for (String[] place : new String[][]{
                {"resource://devtools/", "chrome/devtools/modules/devtools/"},
                {"chrome://devtools/content/", "chrome/devtools/content/"},
                {"chrome://devtools/skin/", "chrome/devtools/skin/"},
                {"devtools/client/locales/", "chrome/en-US/locale/en-US/devtools/client/"},
                {"devtools/shared/locales/", "chrome/en-US/locale/en-US/devtools/shared/"}}) {
            if (address.startsWith(place[0])) return place[1] + address.substring(place[0].length());
        }
        return address.endsWith(".ftl") ? "localization/en-US/" + address : address;
    }

    public static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String text(byte[] content) {
        if (content == null) throw new IllegalStateException("The Firefox release lacks a file the developer tools need");
        return new String(content, StandardCharsets.UTF_8);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
