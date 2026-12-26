// Code the app's build script uses (see app/build.gradle.kts): ReleaseVersions, which numbers every
// build, and what adds Firefox's developer tools to the engine. Plain Java, which the app's tests
// compile too.
plugins {
    java
}

repositories {
    mavenCentral()
}

dependencies {
    // Unpacks the Firefox release, for the build script alone: nothing of it is in the app
    implementation("org.tukaani:xz:1.13")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
