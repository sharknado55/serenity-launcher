pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "Serenity"
include(":app", ":kit")

// serenity-kit is the look all the apps share. It is a submodule in this folder, or lies beside it while working on both.
val kit = listOf("serenity-kit/kit", "../serenity-kit/kit").map(::file).firstOrNull { it.resolve("build.gradle.kts").exists() }
    ?: error("serenity-kit is missing. Get it with: git submodule update --init")
project(":kit").projectDir = kit
