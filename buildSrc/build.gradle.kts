// Code the app's build script uses: ReleaseVersions, which numbers every build (see
// app/build.gradle.kts). Plain Java, so building it needs nothing downloaded.
plugins {
    java
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
