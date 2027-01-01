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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "NuvioCinema"

// Keep build output out of the (synced) source tree when a location is given.
providers.gradleProperty("nuvioBuildRoot").orNull?.let { root ->
    gradle.beforeProject { layout.buildDirectory.set(File(root, path.replace(':', '_'))) }
}
include(":app")
include(":baselineprofile")
// Needs an NDK and FFmpeg sources; the prebuilt AAR in app/libs is used otherwise.
val localFfmpeg = providers.gradleProperty("useLocalFfmpegDecoder").orNull
    ?: providers.environmentVariable("USE_LOCAL_FFMPEG_DECODER").orNull
    ?: file("local.properties").takeIf { it.exists() }?.readLines()
        ?.firstOrNull { it.startsWith("USE_LOCAL_FFMPEG_DECODER=") }?.substringAfter('=')
if (localFfmpeg?.trim() in setOf("true", "1", "yes")) include(":ffmpeg-decoder-downmix")
include(":renderbench")
