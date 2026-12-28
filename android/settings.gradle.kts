pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
// Maven Central rate-limits the shared IPs of hosted runners (429), which used to turn a healthy
// chunk red. Google's public mirror of Maven Central serves the same artifacts and is free; Gradle
// tries these in order, so a throttled central falls through to the mirror instead of failing.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
}
rootProject.name = "QEnglish"
include(":app")
