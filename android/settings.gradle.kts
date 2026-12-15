pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// The foojay toolchain resolver is deliberately absent: it is only needed to
// auto-provision a missing JDK, and CI installs Temurin 21 with setup-java
// before Gradle runs. Keeping it made every configure step depend on the
// Gradle Plugin Portal, which fails a build when the portal hiccups.

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SendSpinDroid"
include(":app", ":player", ":shared", ":conformance-client")
