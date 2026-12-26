pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.mozilla.org/maven2/")
        }
        // Firefox itself, whose developer tools the build adds to the engine (see app/devtools).
        // Gradle downloads a release once and keeps it with the libraries, for every later build
        exclusiveContent {
            forRepository {
                ivy("https://archive.mozilla.org/pub/firefox/releases/") {
                    patternLayout { artifact("[revision]/linux-x86_64/en-US/[module]-[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("org.mozilla.firefox", "firefox") }
        }
    }
}

rootProject.name = "RemBrowse"
include(":app")
