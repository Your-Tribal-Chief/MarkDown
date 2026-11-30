pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "MarkForge"
include(
    ":app",
    ":core:model",
    ":core:data",
    ":core:designsystem",
    ":feature:markdown",
    ":feature:latex",
    ":feature:pdf",
    ":feature:settings",
)
