pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        // Mirrors last: the plugin portal answers from a CDN that occasionally
        // refuses a build outright ("could not resolve plugin artifact"), and
        // Gradle falls through to the next repository when a version is not
        // there, so they cost nothing when the portal works.
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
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
include(":app", ":player", ":shared", ":conformance-client", ":lite")
