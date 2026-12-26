import com.android.build.api.artifact.SingleArtifact
import com.rembrowser.rembrowse.build.DevToolsClient
import com.rembrowser.rembrowse.build.DexRegisters
import com.rembrowser.rembrowse.build.MozillaArchives
import com.rembrowser.rembrowse.build.ReleaseVersions
import com.rembrowser.rembrowse.build.TextChanges
import java.security.MessageDigest
import java.util.Properties
import java.util.TreeMap
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.tukaani.xz.XZInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * The release key (signing/rembrowse.jks, never committed) and its passwords, read from
 * signing/keystore.properties (storePassword, keyPassword; also never committed, written by
 * scripts/change-keystore-password.sh) or else from REMBROWSE_STORE_PASSWORD and
 * REMBROWSE_KEY_PASSWORD. There is deliberately no default password.
 */
class ReleaseSigning(val keystore: File, val storePassword: String?, val keyPassword: String?) {
    val ready: Boolean get() = keystore.isFile && storePassword != null && keyPassword != null

    /** What is missing for signing a release, in words for the build error */
    val missing: List<String> get() = buildList {
        if (!keystore.isFile) add("the keystore (signing/rembrowse.jks)")
        if (storePassword == null) add("the store password")
        if (keyPassword == null) add("the key password")
    }
}

val releaseSigning = run {
    val properties = Properties()
    val file = rootProject.file("signing/keystore.properties")
    if (file.isFile) file.inputStream().use { properties.load(it) }
    fun password(key: String, env: String): String? =
        properties.getProperty(key)?.takeIf { it.isNotEmpty() } ?: System.getenv(env)?.takeIf { it.isNotEmpty() }
    ReleaseSigning(
        keystore = rootProject.file("signing/rembrowse.jks"),
        storePassword = password("storePassword", "REMBROWSE_STORE_PASSWORD"),
        keyPassword = password("keyPassword", "REMBROWSE_KEY_PASSWORD"),
    )
}

/**
 * The last stable version, the one source of every build's version. A stable build is this version;
 * a nightly build (-Prembrowse.channel=nightly -Prembrowse.nightlyNumber=N, N from 1 to 98) leads
 * up to nextVersion and is named "<nextVersion>-nightly.N". versionCode is 100 times
 * (X*10000 + Y*100 + Z), plus 99 for a stable build or N for a nightly, Y and Z at most 99: so
 * 0.16.3-nightly.1 is 160301, above 0.16.2 (versionCode 39), and the stable 0.16.3 is 160399,
 * above all its nightlies (see buildSrc's ReleaseVersions). Bump this for each stable release;
 * the nightlies after it then lead up to a version after the new one.
 */
val releaseVersion = "0.18.0"

/**
 * The version the nightlies lead up to. Once a stable release has reached it, they lead up to that
 * release's next patch until this is raised again.
 */
val nextVersion = "0.18.0"

val buildVersion: ReleaseVersions.Version = ReleaseVersions.forBuild(
    releaseVersion,
    nextVersion,
    project.findProperty("rembrowse.channel")?.toString(),
    project.findProperty("rembrowse.nightlyNumber")?.toString()
)

// A nightly is numbered from releaseVersion, so a stable release tagged without bumping it would
// leave the nightlies numbered below that release: stop the build instead
if (buildVersion.channel == ReleaseVersions.NIGHTLY) {
    val tags = providers.exec {
        commandLine("git", "tag", "--list", "v*")
        workingDir = rootDir
    }.standardOutput.asText.get().lines().filter { it.isNotBlank() }
    ReleaseVersions.newerReleaseTag(releaseVersion, tags)?.let { tag ->
        throw GradleException(
            "The tag $tag is newer than releaseVersion $releaseVersion: a stable release was tagged " +
                "without bumping it. Set releaseVersion in app/build.gradle.kts to that release first."
        )
    }
}

// The processor types an APK is built for, one APK each
val apkAbis = listOf("arm64-v8a", "x86_64")

android {
    namespace = "com.rembrowser.rembrowse"
    // API level 37's second minor release (platforms;android-37.2), which GeckoView requires since 161
    // (Compose 1.13 needs 37.1 or later)
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.rembrowser.rembrowse"
        minSdk = 33
        targetSdk = 36
        // See releaseVersion above
        versionCode = buildVersion.code
        versionName = buildVersion.name

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where installed copies look for updates: update.json and the APKs published beside it
        // (./gradlew publishApk writes them to build/), attached to the latest GitHub release.
        // GitHub's releases/latest/download/<file> redirects to that release's copy, so the address
        // never changes. -Prembrowse.updateUrl=... builds one that looks elsewhere.
        val updateUrl = (project.findProperty("rembrowse.updateUrl") as String?)
            ?: "https://github.com/sakifmostafa/RemBrowse/releases/latest/download/"
        buildConfigField("String", "UPDATE_URL", "\"${updateUrl.trimEnd('/')}/\"")
        // Nightly builds are on the download site, not GitHub (a release's files can't sit in a
        // folder, and only stable versions are GitHub's "latest"): scripts/publish-nightly.sh puts
        // them in its nightly/ folder. -Prembrowse.nightlyUpdateUrl=... builds one that looks elsewhere.
        val nightlyUpdateUrl = (project.findProperty("rembrowse.nightlyUpdateUrl") as String?)
            ?: "https://rembrowse.com/nightly/"
        buildConfigField("String", "NIGHTLY_UPDATE_URL", "\"${nightlyUpdateUrl.trimEnd('/')}/\"")
        // The channel this build came from, "stable" or "nightly": the update channel it starts on
        buildConfigField("String", "CHANNEL", "\"${buildVersion.channel}\"")
    }

    // One APK per CPU type instead of a single 380 MB package carrying both engines.
    splits {
        abi {
            isEnable = true
            reset()
            include(*apkAbis.toTypedArray())
            isUniversalApk = false
        }
    }

    signingConfigs {
        create("rembrowseKey") {
            if (releaseSigning.ready) {
                storeFile = releaseSigning.keystore
                storePassword = releaseSigning.storePassword
                keyAlias = "rembrowse"
                keyPassword = releaseSigning.keyPassword
            }
        }
    }

    buildTypes {
        debug {
            // With the key and its passwords, debug builds are signed like releases so they can
            // be installed over one. Without them they use this machine's debug key.
            if (releaseSigning.ready) {
                signingConfig = signingConfigs.getByName("rembrowseKey")
            }
        }
        release {
            // Removes unused library code, mostly the bundled icon set, and optimises the rest
            // without renaming anything (see proguard-rules.pro)
            isMinifyEnabled = true
            // Drops resources nothing uses (about 0.3 MB)
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Only ever signed with the RemBrowse key: without it, packaging a release stops with
            // an error (see the check below the android block) rather than signing with another key.
            if (releaseSigning.ready) {
                signingConfig = signingConfigs.getByName("rembrowseKey")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The tests check the version numbering with the same code the build uses
    sourceSets.getByName("test").java.srcDir(rootProject.file("buildSrc/src/main/java"))

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all { test ->
                // Opt-in UI renders: ./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots
                (project.findProperty("rembrowse.screenshots") as String?)?.let { dir ->
                    test.systemProperty("rembrowse.screenshots", project.file(dir).absolutePath)
                    test.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                }
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Gecko's crash-report tools: only Mozilla's own crash-reporting component (Android
            // Components' lib-crash) loads them, and RemBrowse does not include it or send crash
            // reports. 2.5 MB of the download, 6.0 MB installed (arm64). Not libcrashhelper.so:
            // GeckoRuntime starts its crash helper service on every launch.
            excludes += "**/libcrashtools.so"
        }
    }

    androidResources {
        // GeckoView's omni.ja is opened inside the APK. Compressed, every engine process (main,
        // web pages, extensions) inflates its own 13 MB copy into memory first; stored, it is
        // read straight from the mapped APK. Firefox for Android does the same.
        noCompress += "ja"
    }
}

// A release is signed with the RemBrowse key or not built at all: an APK signed with any other key
// can't update installed copies. This runs once Gradle knows which tasks it will run, so tests,
// lint and debug builds work without the key; only packaging a release needs it.
gradle.taskGraph.whenReady {
    // Every task that writes a signed (or would-be signed) release APK or bundle, for any flavour:
    // packageRelease, packageReleaseUniversalApk, packageReleaseBundle, signReleaseBundle,
    // bundleRelease, makeApkFromBundleForRelease, extractApks(FromBundle)ForRelease,
    // zipApksForRelease, installRelease. Not packageReleaseResources or
    // bundleReleaseClassesTo*Jar, which tests and lint of the release variant use.
    val releasePackaging = Regex(
        "^(package|bundle|install|makeApkFromBundleFor|extractApksFor|extractApksFromBundleFor|zipApksFor)" +
            "[A-Za-z]*Release(UniversalApk|Bundle)?$|^sign[A-Za-z]*ReleaseBundle$"
    )
    if (allTasks.none { it.project == project && releasePackaging.matches(it.name) }) return@whenReady
    // Android Studio's "Generate Signed APK" passes its own keystore this way, which would take
    // the place of the RemBrowse key without any error
    (findProperty("android.injected.signing.store.file") as String?)?.let { injected ->
        if (file(injected).canonicalFile != releaseSigning.keystore.canonicalFile) {
            throw GradleException(
                "A release build must be signed with signing/rembrowse.jks, not $injected " +
                    "(android.injected.signing.store.file)."
            )
        }
    }
    if (!releaseSigning.ready) {
        throw GradleException(
            "A release build must be signed with the RemBrowse key, and " +
                releaseSigning.missing.joinToString(" and ") +
                (if (releaseSigning.missing.size == 1) " is missing. " else " are missing. ") +
                "Put the keystore at signing/rembrowse.jks and its passwords in signing/keystore.properties " +
                "(storePassword=... and keyPassword=...), or set REMBROWSE_STORE_PASSWORD and " +
                "REMBROWSE_KEY_PASSWORD. See docs/BUILD_AND_TEST_GUIDE.md, section 5."
        )
    }
}

/**
 * The Firefox release that has the same source as GeckoView below, and the SHA-256 of its Linux
 * archive (from SHA256SUMS in the release's folder on archive.mozilla.org). The build stops when the
 * two don't fit together: see "Updating the engine" in docs/BUILD_AND_TEST_GUIDE.md.
 */
val firefoxVersion = "162.0.2"
val firefoxSha256 = "3d49013a713e8b3d17782bfc691fc1990f8a29b95c6548b6916b9c7a15106a31"

/**
 * Empty while the two are the same build. Some versions of GeckoView, such as one with a fix for
 * Android alone, have no Firefox release of their own. The nearest one can stand in: its build id
 * goes here, and the build makes sure that the engine's half of the tools is the same in both.
 */
val otherFirefoxBuild = ""

val firefoxRelease = configurations.create("firefoxRelease") { isCanBeConsumed = false }

val unpackFirefoxTools = tasks.register<UnpackFirefoxTools>("unpackFirefoxTools") {
    release.from(firefoxRelease)
    sha256.set(firefoxSha256)
    tools.set(layout.buildDirectory.file("intermediates/firefox-tools/firefox-$firefoxVersion.jar"))
}

androidComponents {
    // Release APKs store the native engine compressed, which halves the download.
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
    }
    // Every build ships GeckoView with two of its scripts patched, and with the window of Firefox's
    // developer tools (see PatchGeckoOmniJa)
    onVariants { variant ->
        val patch = tasks.register<PatchGeckoOmniJa>("patch${variant.name.replaceFirstChar(Char::uppercase)}GeckoOmniJa") {
            firefoxTools.set(unpackFirefoxTools.flatMap { it.tools })
            otherBuild.set(otherFirefoxBuild)
            devTools.set(layout.projectDirectory.dir("devtools"))
        }
        variant.artifacts.use(patch)
            .wiredWithDirectories(PatchGeckoOmniJa::inputAssets, PatchGeckoOmniJa::outputAssets)
            .toTransform(SingleArtifact.ASSETS)
    }
}

// Builds the installable APKs and copies them to <repo>/build under stable names, ready to be
// committed, with update.json for the app's update check. The README's "Download latest" links
// point at these files. -Prembrowse.publishDir=/absolute/path writes them there instead.
tasks.register<Copy>("publishApk") {
    group = "distribution"
    description = "Builds release APKs and copies them to the repository's build/ folder."
    dependsOn("assembleRelease")
    val versionName = android.defaultConfig.versionName
    val versionCode = android.defaultConfig.versionCode
    val minSdk = android.defaultConfig.minSdk
    val channel = buildVersion.channel
    val target = (project.findProperty("rembrowse.publishDir") as String?)?.takeIf { it.isNotBlank() }
        ?.let { path ->
            val dir = File(path)
            require(dir.isAbsolute) { "-Prembrowse.publishDir must be an absolute path, not \"$path\"" }
            rootProject.layout.projectDirectory.dir(dir.path)
        }
        ?: rootProject.layout.projectDirectory.dir("build")
    // The commit the APKs were built from, recorded in update.json
    val commit = providers.exec {
        commandLine("git", "rev-parse", "HEAD")
        workingDir = rootDir
    }.standardOutput.asText.map { it.trim() }
    from(layout.buildDirectory.dir("outputs/apk/release")) {
        // Only this build's: the folder keeps APKs of earlier versions, as nightlies change the name.
        // Exact names, so a stable X.Y.Z never takes an X.Y.Z-nightly.N APK, nor the other way round
        include(apkAbis.map { abi -> "RemBrowse-v$versionName-$abi-release.apk" })
        rename { it.replace("-v$versionName", "").replace("-release", "") }
    }
    into(target)
    doFirst {
        // R8 can compile a method that large wrongly, and only the release has it: see DexRegisters
        source.files.forEach { apk ->
            val tooLarge = DexRegisters.above(apk, DexRegisters.MOST)
            check(tooLarge.isEmpty()) { "${apk.name} isn't fit for release, split up what makes this so large: $tooLarge" }
        }
    }
    doLast {
        val dir = target.asFile
        dir.resolve("VERSION.txt").writeText("RemBrowse $versionName (versionCode $versionCode)\n")
        // What the app's update check reads: the version, the oldest Android it installs on (an
        // older device is not offered it), and each APK's size and SHA-256 so a download can be
        // checked before it is installed
        val apks = dir.listFiles { file -> file.name.startsWith("RemBrowse-") && file.name.endsWith(".apk") }
            .orEmpty()
            .sortedBy { it.name }
            .joinToString(",\n") { apk ->
                val abi = apk.name.removePrefix("RemBrowse-").removeSuffix(".apk")
                val digest = MessageDigest.getInstance("SHA-256")
                apk.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                val sha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
                "    \"$abi\": {\"file\": \"${apk.name}\", \"size\": ${apk.length()}, \"sha256\": \"$sha\"}"
            }
        dir.resolve("update.json").writeText(
            "{\n  \"versionName\": \"$versionName\",\n  \"versionCode\": $versionCode,\n  \"minSdk\": $minSdk,\n" +
                "  \"channel\": \"$channel\",\n  \"commit\": \"${commit.get()}\",\n" +
                "  \"apks\": {\n$apks\n  }\n}\n"
        )
    }
}

base {
    // Follows versionName so the APK name never drifts from the version it contains
    archivesName.set("RemBrowse-v${android.defaultConfig.versionName}")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.20.0")
    // The launch screen (installSplashScreen, Theme.SplashScreen), in the light or dark chrome colour
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.activity:activity-compose:1.13.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Mozilla GeckoView — real browser engine with native WebExtensions (.xpi)
    implementation("org.mozilla.geckoview:geckoview:162.0.20261218144139")

    // Firefox, for the window of its developer tools: not in the app as a whole (see PatchGeckoOmniJa)
    firefoxRelease("org.mozilla.firefox:firefox:$firefoxVersion@tar.xz")

    // Networking: the update check and download, the add-on catalogue, notification icons
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    // Site and add-on icons. Coil 3 loads nothing from the network by itself: its network
    // fetcher (coil-network-core) is given a client over the engine's own network stack
    // (engine/GeckoImageNetworkClient.kt), so icons go the way pages do
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-core:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // SSH for terminal tabs: ConnectBot's client library (BSD 3-Clause), made for Android
    implementation("org.connectbot:sshlib:2.2.53")

    // Unit & Headless Robolectric + Compose UI Tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.json:json:20261213")
    // A real SSH server inside the tests, for the terminal's end-to-end checks (tests only)
    testImplementation("org.apache.sshd:sshd-core:2.21.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

/**
 * Takes the files the developer tools may need out of a Firefox release, once it is certain that it
 * is the release meant.
 */
abstract class UnpackFirefoxTools : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val release: ConfigurableFileCollection

    @get:Input
    abstract val sha256: Property<String>

    /** The files, under the paths they have in Firefox's own archives. */
    @get:OutputFile
    abstract val tools: RegularFileProperty

    @TaskAction
    fun unpack() {
        val archive = release.singleFile
        val found = MessageDigest.getInstance("SHA-256").let { digest ->
            archive.inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        check(found == sha256.get()) {
            "${archive.name} has the SHA-256 $found, not firefoxSha256 from app/build.gradle.kts. After a new " +
                "firefoxVersion, set it to the one in SHA256SUMS of that release on archive.mozilla.org. " +
                "Otherwise the download is not Mozilla's: delete $archive and find out why."
        }
        val files = TreeMap<String, ByteArray>()
        val take = MozillaArchives.FileReader { jar ->
            MozillaArchives.readJar(jar, DevToolsClient::mayBeNeeded).forEach(files::putIfAbsent)
        }
        XZInputStream(archive.inputStream().buffered(1 shl 20)).use { tar ->
            MozillaArchives.readTar(tar, mapOf("firefox/omni.ja" to take, "firefox/browser/omni.ja" to take))
        }
        ZipOutputStream(tools.get().asFile.outputStream().buffered()).use { out ->
            for ((name, content) in files) {
                out.putNextEntry(ZipEntry(name).apply { time = 0 })
                out.write(content)
                out.closeEntry()
            }
        }
    }
}

/**
 * Makes two kinds of changes to GeckoView's `omni.ja`, the archive with the engine's own scripts and
 * pages. Every other entry is copied unchanged, in the same order and with the same compression
 * method; new ones come after them.
 *
 * It adds the window of Firefox's developer tools, which GeckoView leaves out: which files, and what
 * RemBrowse changes in them and in the engine's half of the tools, is in app/devtools (see the
 * README there, and buildSrc's DevToolsClient, which puts it together).
 *
 * And it changes five of the scripts (see [PATCHES]):
 *
 * - [PROXY_SCRIPT] lets extensions use the WebExtensions `proxy.settings` API, which GeckoView
 *   refuses on Android. Firefox's code for it throws "proxy.settings is not supported on
 *   android." before doing anything there (Mozilla bug 1725981). VPN extensions such as Proton
 *   VPN use the API to take control of the proxy setting, then route each request through
 *   `proxy.onRequest`, which Android does support; the refusal stops them from connecting at
 *   all. Its two Android-only refusals are skipped, and a preference that only desktop Firefox
 *   defines gets a default where the script reads it.
 * - [NAVIGATION_SCRIPT] says of each address it reports whether the page there is one that only
 *   says that it couldn't be loaded, and whether it is a new page at all. The engine knows, and
 *   GeckoView tells the app neither (see ArrivedPageListener).
 * - [WINDOW_SCRIPT] and [EXTENSION_TABS_SCRIPT] give back the memory of a closed tab. The engine
 *   keeps a tab's window for as long as anything holds on to it, and two things did: GeckoView's own
 *   listeners, and what is noted for the tab about each extension's button. About 0.5 MB stayed of
 *   every tab ever closed, until the app ended. Either change alone does nothing.
 * - [WINDOW_SCRIPT] and [CONTENT_SCRIPT] have the engine's front window follow the app's focus. A new
 *   window comes to the front by itself, also for a tab that opens beside or behind a page, and the
 *   text box being typed in there then hears no more of the keyboard (see PageKeys.kt).
 *
 * The task checks its own result and fails the build if the code it expects is not found
 * exactly once, so a GeckoView update that changes a script is noticed instead of shipping
 * unpatched.
 */
abstract class PatchGeckoOmniJa : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputAssets: DirectoryProperty

    /** Firefox's files, from [UnpackFirefoxTools]. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val firefoxTools: RegularFileProperty

    /** The build id of the Firefox release, if it isn't the engine's (see `otherFirefoxBuild`). */
    @get:Input
    abstract val otherBuild: Property<String>

    /** app/devtools. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val devTools: DirectoryProperty

    @get:OutputDirectory
    abstract val outputAssets: DirectoryProperty

    @TaskAction
    fun patch() {
        val input = inputAssets.get().asFile
        val output = outputAssets.get().asFile
        output.deleteRecursively()
        input.copyRecursively(output)
        val source = File(input, OMNI_JA)
        check(source.isFile) { "GeckoView's $OMNI_JA is missing from the merged assets" }
        val target = File(output, OMNI_JA)
        val (changed, added) = ZipFile(source).use(::changesTo)
        rewriteOmniJa(source, target, changed, added)
        verify(source, target, changed, added)
    }

    /** The entries that get another content, and the new ones. */
    private fun changesTo(engine: ZipFile): Pair<Map<String, ByteArray>, Map<String, ByteArray>> {
        fun read(name: String): ByteArray {
            val entry = checkNotNull(engine.getEntry(name)) { "$name was not found in $OMNI_JA" }
            return engine.getInputStream(entry).use { it.readBytes() }
        }

        val own = devTools.get().asFile
        fun text(name: String) = own.resolve(name).readText()
        DevToolsClient.checkFiles(
            text("files.txt"),
            listOf("changes", "own").flatMap { own.resolve(it).walkTopDown() }.filter { it.isFile }
                .mapTo(HashSet()) { it.relativeTo(own).invariantSeparatorsPath }
        )
        val tools = DevToolsClient.build(
            ZipFile(firefoxTools.get().asFile).use { zip ->
                zip.entries().asSequence().associate { it.name to zip.getInputStream(it).use { file -> file.readBytes() } }
            },
            engine.entries().asSequence().mapTo(HashSet()) { it.name },
            ::read,
            DevToolsClient.Recipe(
                text("also-packed.txt"),
                text("left-out.txt"),
                text("replaced.txt"),
                own.resolve("changes").listFiles().orEmpty().sortedBy { it.name }
                    .fold(TextChanges()) { changes, patch -> changes.add(patch.name, patch.readText()) },
                own.resolve("own").let { root ->
                    root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readBytes() }
                }
            ),
            otherBuild.get()
        )
        // app/devtools may change one of these as well: then this is about what it has made of it
        val scripts = PATCHES.keys.associateWith { name ->
            patchScript(name, (tools.changed[name] ?: read(name)).toString(Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
        }
        return tools.changed + scripts to tools.added
    }

    private fun rewriteOmniJa(source: File, target: File, changed: Map<String, ByteArray>, added: Map<String, ByteArray>) {
        ZipFile(source).use { zip ->
            ZipOutputStream(target.outputStream().buffered()).use { out ->
                out.setLevel(Deflater.BEST_COMPRESSION)
                fun write(entry: ZipEntry, bytes: ByteArray) {
                    out.putNextEntry(copyOf(entry, bytes))
                    out.write(bytes)
                    out.closeEntry()
                }
                for (entry in zip.entries()) {
                    write(entry, changed[entry.name] ?: zip.getInputStream(entry).use { it.readBytes() })
                }
                val packed = zip.getEntry(PROXY_SCRIPT)
                for ((name, bytes) in added) {
                    write(ZipEntry(name).apply { time = packed.time; method = ZipEntry.DEFLATED }, bytes)
                }
            }
        }
    }

    /**
     * A new entry like [entry] for [bytes], with every size and checksum filled in up front so
     * no data descriptors are written: the archive keeps the plain layout Gecko's own build
     * produces.
     */
    private fun copyOf(entry: ZipEntry, bytes: ByteArray): ZipEntry = ZipEntry(entry.name).apply {
        time = entry.time
        method = entry.method
        size = bytes.size.toLong()
        crc = CRC32().apply { update(bytes) }.value
        compressedSize = if (entry.method == ZipEntry.STORED) bytes.size.toLong() else deflatedSize(bytes)
    }

    private fun deflatedSize(bytes: ByteArray): Long {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (!deflater.finished()) total += deflater.deflate(buffer)
            return total
        } finally {
            deflater.end()
        }
    }

    /** Reads every entry back (which checks its CRC) and checks that only those meant to changed. */
    private fun verify(source: File, target: File, changed: Map<String, ByteArray>, added: Map<String, ByteArray>) {
        ZipFile(source).use { before ->
            ZipFile(target).use { after ->
                val names = before.entries().toList().map { it.name }
                check(after.entries().toList().map { it.name } == names + added.keys) {
                    "Patched $OMNI_JA lost or reordered entries"
                }
                for (name in names + added.keys) {
                    val expected = changed[name] ?: added[name]
                        ?: before.getInputStream(before.getEntry(name)).use { it.readBytes() }
                    val new = after.getInputStream(after.getEntry(name)).use { it.readBytes() }
                    check(expected.contentEquals(new)) { "Patched $OMNI_JA changed $name" }
                }
                for ((name, patches) in PATCHES) {
                    val script = after.getInputStream(after.getEntry(name)).use { it.readBytes() }.toString(Charsets.UTF_8)
                    check(patches.all { (from, to) -> from !in script && to in script }) { "$name was not patched" }
                }
            }
        }
    }

    companion object {
        const val OMNI_JA = "omni.ja"
        const val PROXY_SCRIPT = "chrome/toolkit/content/extensions/parent/ext-proxy.js"
        const val NAVIGATION_SCRIPT = "modules/GeckoViewNavigation.sys.mjs"
        const val WINDOW_SCRIPT = "chrome/geckoview/content/geckoview.js"
        const val CONTENT_SCRIPT = "modules/GeckoViewContent.sys.mjs"
        const val EXTENSION_TABS_SCRIPT = "chrome/geckoview/content/ext-android.js"
        const val PATCH_MARKER = "RemBrowse: proxy.settings is allowed on Android"

        /**
         * What is replaced in each script, as Firefox 162 has them; every text is expected there
         * exactly once.
         */
        val PATCHES: Map<String, List<Pair<String, String>>> = mapOf(
            PROXY_SCRIPT to listOf(
                // The refusal in validate(), which get(), set(), clear() and onChange all run
                "if (AppConstants.platform == \"android\") {" to "if (false /* $PATCH_MARKER */) {",
                // The refusal in set()
                "if (AppConstants.platform === \"android\") {" to "if (false /* $PATCH_MARKER */) {",
                // get() reads a preference that only desktop Firefox defines. On Android the read
                // throws, so get() fails and an extension that checks its control after set()
                // (Proton VPN does) gives up. Its desktop default is false.
                "getBoolPref(\n                  \"network.proxy.share_proxy_settings\"\n                )" to
                    "getBoolPref(\n                  \"network.proxy.share_proxy_settings\",\n" +
                    "                  false /* RemBrowse: defined only on desktop */\n                )",
                // set() asks the enterprise policy service, which Android builds do not include, so
                // Services.policies is null there and the call throws. Gecko's own code guards it
                // the same way (Services.policies && ...).
                "if (!Services.policies.isAllowed(\"changeProxySettings\")) {" to
                    "if (Services.policies && !Services.policies.isAllowed(\"changeProxySettings\")) {"
            ),
            NAVIGATION_SCRIPT to listOf(
                // The engine marks an error page as one only while it is new. Its window tells it
                // from then on, also after it was kept for Back and Forward.
                "  onLocationChange(aWebProgress, aRequest, aLocationURI) {" to """
                    |  // RemBrowse: what is at an address, which the address itself doesn't say. A page that only
                    |  // says that it couldn't be loaded has the address that failed, and once the engine has kept
                    |  // it for Back or Forward nothing it reports tells that page from any other.
                    |  _arrivedPage(aFlags) {
                    |    if (aFlags & Ci.nsIWebProgressListener.LOCATION_CHANGE_SAME_DOCUMENT) {
                    |      return "same";
                    |    }
                    |    this._errorPages ??= new WeakSet();
                    |    const page = this.browser.browsingContext?.currentWindowGlobal;
                    |    if (aFlags & Ci.nsIWebProgressListener.LOCATION_CHANGE_ERROR_PAGE) {
                    |      if (page) {
                    |        this._errorPages.add(page);
                    |      }
                    |      return "new-error";
                    |    }
                    |    return page && this._errorPages.has(page) ? "kept-error" : "new";
                    |  }
                    |
                    |  onLocationChange(aWebProgress, aRequest, aLocationURI, aFlags) {
                """.trimMargin(),
                "      isTopLevel: aWebProgress.isTopLevel,\n      permissions,\n" to
                    "      isTopLevel: aWebProgress.isTopLevel,\n" +
                    "      arrivedPage: aWebProgress.isTopLevel ? this._arrivedPage(aFlags) : null,\n" +
                    "      permissions,\n"
            ),
            WINDOW_SCRIPT to listOf(
                // As the window unloads: the listeners its modules still have, then its own
                """
                    |        module.onDestroy();
                    |      });
                    |
                    |      this._modules.clear();
                    |    });
                """.trimMargin() to """
                    |        module.onDestroy();
                    |        // RemBrowse: whatever still listens to a closed window keeps it in memory
                    |        module.impl?.unregisterListener();
                    |      });
                    |
                    |      this._modules.clear();
                    |      WindowEventDispatcher.unregisterListener(this, [
                    |        "GeckoView:UpdateModuleState",
                    |        "GeckoView:UpdateInitData",
                    |        "GeckoView:UpdateSettings",
                    |      ]);
                    |    });
                """.trimMargin(),
                // After a moment: the app gives a tab that opens in front the focus only once it is there,
                // and the page before would be told that it has the focus again, and then that it hasn't.
                // An extension's popup comes without the app's focus, and is in front of the page all the same.
                "    });\n\n    browser.addEventListener(\"WillChangeBrowserRemoteness\", () =>\n" to """
                    |    });
                    |
                    |    // RemBrowse: a new window has come to the front by itself. The one that has the app's focus gets it back.
                    |    const hasFocusOfApp = w =>
                    |      w.moduleManager?._modules.get("GeckoViewContent")?.impl?._focused;
                    |    const giveFrontBack = () => {
                    |      if (hasFocusOfApp(window) || this.settings.isExtensionPopup) {
                    |        return;
                    |      }
                    |      const front =
                    |        Services.wm.getMostRecentWindow("navigator:popup") ??
                    |        [...Services.wm.getEnumerator("navigator:geckoview")].find(hasFocusOfApp);
                    |      if (front) {
                    |        Services.focus.setFocus(front.moduleManager.browser, Services.focus.FLAG_RAISE);
                    |      }
                    |    };
                    |    window.addEventListener("activate", () => setTimeout(giveFrontBack, 100), { once: true });
                    |
                    |    browser.addEventListener("WillChangeBrowserRemoteness", () =>
                    |
                """.trimMargin()
            ),
            CONTENT_SCRIPT to listOf(
                "        if (aData.focused) {\n          this.browser.focus();\n" to """
                    |        if (aData.focused) {
                    |          // RemBrowse: and its window comes to the front, if another one is there
                    |          Services.focus.setFocus(this.browser, Services.focus.FLAG_RAISE);
                    |
                """.trimMargin()
            ),
            EXTENSION_TABS_SCRIPT to listOf(
                // Its keys are the tabs themselves, and each has its window
                "    this.tabData = new Map();\n" to
                    "    this.tabData = new WeakMap(); // RemBrowse: a Map kept every closed tab in memory\n"
            )
        )

        fun patchScript(name: String, script: String): String = PATCHES.getValue(name).fold(script) { text, (from, to) ->
            val found = text.split(from).size - 1
            check(found == 1) {
                "Expected `$from` once in $name but found it $found times. " +
                    "GeckoView's code changed: review the patch in app/build.gradle.kts."
            }
            text.replace(from, to)
        }
    }
}
