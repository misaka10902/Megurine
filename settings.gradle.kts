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
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 打过 float 输出补丁的 Media3 ExoPlayer（高精度输出特性依赖），其余模块仍用官方 1.11.0
        maven {
            url = uri("third_party/media3-exoplayer/maven")
            content {
                includeModule("androidx.media3", "media3-exoplayer")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "Hyper音乐"
include(":app")
