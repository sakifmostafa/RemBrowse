# R8 removes unused code from release builds and optimises the rest, with the rules the Android
# Gradle Plugin ships for that (proguard-android-optimize.txt) and the ones here. Nothing is
# renamed, so a stack trace still names real classes and methods. Methods that were merged into
# their caller are missing from it, and the line numbers are R8's own: the build's mapping.txt
# translates both (see "Reading a stack trace" in docs/BUILD_AND_TEST_GUIDE.md).
#
# The tests run the code as compiled, before R8. After updating R8 (it comes with the Android
# Gradle Plugin), Kotlin or a library that finds classes by name, try a release build on a device.
-dontobfuscate

# GeckoView is driven from native code and by reflection; keep all of it.
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }

# GeckoView writes the address of every page it opens to the log, those of private tabs too, and a
# bug report takes the log along. Notes for debugging have no place in a release.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# SnakeYAML (a GeckoView dependency) refers to desktop-Java bean classes that Android does not
# have. That code path is never reached on Android.
-dontwarn java.beans.**

# GeckoView parses its startup configuration file (see EngineConfig) with SnakeYAML, which
# finds fields and constructors by reflection. Keep it whole, so nothing it needs at startup
# can be shrunk away.
-keep class org.yaml.snakeyaml.** { *; }

# The SSH library (ConnectBot sshlib, Trilead's API) creates its ciphers, MACs and key
# exchanges from class names. Keep it, and the post-quantum key exchange code it calls, whole,
# so a release build connects exactly like a debug one.
-keep class com.trilead.ssh2.** { *; }
-keep class org.connectbot.** { *; }
-keep class asia.hombre.** { *; }

# sshlib uses only Tink's Ed25519 and X25519 primitives, which it calls directly (so they are
# kept). Tink's keysets, JWT and key downloading need protobuf, Gson and Google's HTTP client,
# which sshlib leaves out on purpose; that code is never reached.
-dontwarn com.google.protobuf.**
-dontwarn com.google.gson.**
-dontwarn com.google.api.client.**
