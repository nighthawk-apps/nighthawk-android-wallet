enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        val isRepoRestrictionEnabled = true

        val googleGroups = listOf(
            "androidx.navigation",
            "com.android.tools",
            "com.google.testing.platform"
        )
        val googleRegexes = listOf(
            "androidx.*",
            "com\\.android.*",
            "com\\.android\\.tools.*"
        )
//        val wtfGroups = listOf("wtf.emulator")

        mavenCentral {
            if (isRepoRestrictionEnabled) {
                content {
                    /*wtfGroups.forEach {
                        includeGroup(it)
                    }*/
                }
            }
        }
        google {
            if (isRepoRestrictionEnabled) {
                content {
                    googleGroups.forEach {
                        includeGroup(it)
                    }
                    googleRegexes.forEach {
                        includeGroupByRegex(it)
                    }
                }
            }
        }
        gradlePluginPortal {
            if (isRepoRestrictionEnabled) {
                content {
                    (/*wtfGroups + */googleGroups).forEach {
                        excludeGroup(it)
                    }
                    googleRegexes.forEach {
                        excludeGroupByRegex(it)
                    }
                }
            }
        }
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    @Suppress("UnstableApiUsage")
    repositories {
        val isRepoRestrictionEnabled = true

        val googleGroups = listOf(
            "androidx.benchmark",
            "androidx.navigation",
            "com.android.tools",
            "com.google.android.material",
            "com.google.testing.platform",
            "com.google.android.apps.common.testing.accessibility.framework"
        )
        val googleRegexes = listOf(
            "androidx.*",
            "com\\.android.*",
            "com\\.android\\.tools.*"
        )
//        val wtfGroups = listOf("wtf.emulator")

        google {
            if (isRepoRestrictionEnabled) {
                content {
                    googleGroups.forEach {
                        includeGroup(it)
                    }
                    googleRegexes.forEach {
                        includeGroupByRegex(it)
                    }
                }
            }
        }
        mavenCentral {
            if (isRepoRestrictionEnabled) {
                content {
                    (/*wtfGroups + */googleGroups).forEach {
                        excludeGroup(it)
                    }
                    googleRegexes.forEach {
                        excludeGroupByRegex(it)
                    }
                }
            }
        }
        // Explicit resolver for ktlint CLI (same coordinates as Maven Central; handy for mirrors / restricted repos).
        maven(url = uri("https://repo.maven.apache.org/maven2/")) {
            name = "MavenCentralApacheMirror"
            content {
                includeGroup("com.pinterest.ktlint")
                includeGroupByRegex("com\\.pinterest\\.ktlint(\\..*)?")
            }
        }
        maven("https://jitpack.io") {

        }
    }
}

rootProject.name = "darkfi-nighthawk-wallet-android"

includeBuild("build-conventions-stealth")

include("app")
include("build-info-lib")
include("configuration-api-lib")
include("configuration-impl-android-lib")
include("preference-api-lib")
include("preference-impl-android-lib")
include("darkfi-android-sdk")
include("spackle-lib")
include("spackle-android-lib")
include("test-lib")
include("ui-benchmark-test")
include("ui-design-lib")
include("ui-integration-test")
include("ui-lib")
include("ui-screenshot-test")
