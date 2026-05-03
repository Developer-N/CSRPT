pluginManagement {
    repositories {
//        maven("https://maven.myket.ir")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
//        maven("https://maven.myket.ir")
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
rootProject.name = "CSRPT"
include(":SunnahCalendar")
//includeBuild("gradlePlugins")
//include(":wear")
include(":lintChecks")
