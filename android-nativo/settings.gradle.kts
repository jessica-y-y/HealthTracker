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

rootProject.name = "HealthTracker"

// nucleo: regras em Kotlin puro, sem Android, testáveis em qualquer máquina
include(":nucleo")

// app: interface, banco cifrado e integrações do Android
include(":app")
