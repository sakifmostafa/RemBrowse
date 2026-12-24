package com.rembrowser.rembrowse.build;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The version name and versionCode of a build, worked out from the last stable version and the
 * update channel. app/build.gradle.kts uses it to number every build, and the app's unit tests
 * compile this same file to check the numbers, so the two cannot drift apart.
 *
 * <p>A version X.Y.Z has the code {@code X*10000 + Y*100 + Z}, with Y and Z at most 99:
 * <ul>
 *   <li>A stable build of X.Y.Z is named "X.Y.Z" with versionCode {@code code(X.Y.Z)*100 + 99}.</li>
 *   <li>Nightly build N (1 to 98) after the stable X.Y.Z leads up to the next version, which is
 *       the build's nextVersion when that is above X.Y.Z and otherwise the next patch, X.Y.(Z+1).
 *       It is named "X.Y.(Z+1)-nightly.N" with versionCode {@code code(X.Y.(Z+1))*100 + N}.</li>
 * </ul>
 * So 0.16.3-nightly.1 (160301) installs over 0.16.2, which shipped as versionCode 39, and over
 * every earlier nightly, and the stable 0.16.3 (160399) installs over every 0.16.3 nightly. Each
 * stable release must bump the build's releaseVersion; nightlies then count again from 1 towards
 * the version after it.
 */
public final class ReleaseVersions {

    public static final String STABLE = "stable";
    public static final String NIGHTLY = "nightly";

    /** The highest nightly number: 99 is the stable build's slot. */
    public static final int MAX_NIGHTLY = 98;

    private static final Pattern VERSION = Pattern.compile("(\\d{1,4})\\.(\\d{1,2})\\.(\\d{1,2})");

    /** A stable release's tag, vX.Y.Z (any number of digits, so a malformed one still counts). */
    private static final Pattern RELEASE_TAG = Pattern.compile("v(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})");

    private ReleaseVersions() {
    }

    /** A build's version name and versionCode, and the channel it was built for. */
    public static final class Version {
        public final String name;
        public final int code;
        public final String channel;

        Version(String name, int code, String channel) {
            this.name = name;
            this.code = code;
            this.channel = channel;
        }

        @Override
        public String toString() {
            return name + " (" + code + ", " + channel + ")";
        }
    }

    /** {@code X*10000 + Y*100 + Z} for "X.Y.Z"; Y and Z must be at most 99. */
    public static int code(String version) {
        int[] parts = parse(version);
        return parts[0] * 10000 + parts[1] * 100 + parts[2];
    }

    /** The stable build of {@code releaseVersion}. */
    public static Version stable(String releaseVersion) {
        return new Version(releaseVersion, versionCode(code(releaseVersion), 99), STABLE);
    }

    /** Nightly build {@code number} after the stable {@code releaseVersion}, leading up to {@link #next}. */
    public static Version nightly(String releaseVersion, String nextVersion, int number) {
        if (number < 1 || number > MAX_NIGHTLY) {
            throw new IllegalArgumentException(
                "The nightly number must be from 1 to " + MAX_NIGHTLY + ", not " + number);
        }
        String next = next(releaseVersion, nextVersion);
        return new Version(next + "-" + NIGHTLY + "." + number, versionCode(code(next), number), NIGHTLY);
    }

    /** The version after {@code releaseVersion}: {@code nextVersion} if it is above it, else its next patch. */
    public static String next(String releaseVersion, String nextVersion) {
        if (code(nextVersion) > code(releaseVersion)) return nextVersion;
        int[] parts = parse(releaseVersion);
        if (parts[2] == 99) {
            throw new IllegalArgumentException(
                releaseVersion + " has no next patch version (it would be above 99); release a new minor version");
        }
        return parts[0] + "." + parts[1] + "." + (parts[2] + 1);
    }

    /**
     * The build asked for by the Gradle properties rembrowse.channel ("stable" when null or blank)
     * and rembrowse.nightlyNumber (required for a nightly, unused for a stable build).
     */
    public static Version forBuild(String releaseVersion, String nextVersion, String channel, String nightlyNumber) {
        String chosen = channel == null || channel.trim().isEmpty() ? STABLE : channel.trim();
        if (STABLE.equals(chosen)) return stable(releaseVersion);
        if (!NIGHTLY.equals(chosen)) {
            throw new IllegalArgumentException(
                "-Prembrowse.channel must be \"stable\" or \"nightly\", not \"" + chosen + "\"");
        }
        if (nightlyNumber == null || nightlyNumber.trim().isEmpty()) {
            throw new IllegalArgumentException(
                "A nightly build needs -Prembrowse.nightlyNumber=N (1 to " + MAX_NIGHTLY + ")");
        }
        int number;
        try {
            number = Integer.parseInt(nightlyNumber.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "-Prembrowse.nightlyNumber must be a whole number from 1 to " + MAX_NIGHTLY + ", not \"" + nightlyNumber + "\"");
        }
        return nightly(releaseVersion, nextVersion, number);
    }

    /**
     * The newest of {@code tags} that names a stable version (vX.Y.Z) above {@code releaseVersion},
     * or null if there is none. One is there when a stable release was tagged without bumping
     * releaseVersion: nightlies built then would be numbered below that release. Versions are
     * compared number by number, so v0.16.10 is above v0.16.9.
     */
    public static String newerReleaseTag(String releaseVersion, Iterable<String> tags) {
        int[] release = parse(releaseVersion);
        long[] current = {release[0], release[1], release[2]};
        String newest = null;
        long[] newestParts = current;
        for (String tag : tags) {
            Matcher matcher = RELEASE_TAG.matcher(tag == null ? "" : tag.trim());
            if (!matcher.matches()) continue;
            long[] parts = {
                Long.parseLong(matcher.group(1)),
                Long.parseLong(matcher.group(2)),
                Long.parseLong(matcher.group(3))
            };
            if (compare(parts, newestParts) > 0) {
                newest = tag.trim();
                newestParts = parts;
            }
        }
        return newest;
    }

    private static int compare(long[] a, long[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) return Long.compare(a[i], b[i]);
        }
        return 0;
    }

    private static int versionCode(int versionNumber, int slot) {
        long code = (long) versionNumber * 100 + slot;
        // Google Play's limit, which Android's own installer shares in practice
        if (code > 2_100_000_000L) throw new IllegalArgumentException("versionCode " + code + " is too large");
        return (int) code;
    }

    private static int[] parse(String version) {
        Matcher matcher = VERSION.matcher(version == null ? "" : version);
        if (!matcher.matches()) {
            throw new IllegalArgumentException(
                "A version must be X.Y.Z with Y and Z at most 99, not \"" + version + "\"");
        }
        return new int[] {
            Integer.parseInt(matcher.group(1)),
            Integer.parseInt(matcher.group(2)),
            Integer.parseInt(matcher.group(3))
        };
    }
}
