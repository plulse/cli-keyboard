// Google's copy of Maven Central comes first, because Maven Central itself often turns GitHub's machines away (error 429).
pluginManagement { repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2"); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2"); mavenCentral() } }
rootProject.name = "cli-keyboard"
include(":app")

// Only for the test on a virtual phone: a login page with a pretend password manager, and a pretend CLI GIFs.
include(":helper")
project(":helper").projectDir = file("phone/helper")
include(":gifs")
project(":gifs").projectDir = file("phone/gifs")
