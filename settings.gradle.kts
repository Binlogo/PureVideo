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
        maven {
            url = uri("https://artifact.bytedance.com/repository/Volcengine")
            name = ""
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://artifact.bytedance.com/repository/Volcengine")
            name = ""
        }
    }
}

rootProject.name = "PureVideo"

include(":app", ":youtube-protocol")

val smartTube = file("third_party/SmartTube")
val mediaServiceCore = smartTube.resolve("MediaServiceCore")
check(mediaServiceCore.resolve("core_settings.gradle").isFile &&
    smartTube.resolve("SharedModules/core_settings.gradle").isFile) {
    "Missing SmartTube dependencies. Run git submodule update --init --recursive"
}
gradle.extra["mediaServiceCoreRoot"] = mediaServiceCore
apply(from = mediaServiceCore.resolve("core_settings.gradle"))
listOf(":appupdatechecker2", ":sharedtests").forEach { project(it).buildFileName = "skip.gradle" }
