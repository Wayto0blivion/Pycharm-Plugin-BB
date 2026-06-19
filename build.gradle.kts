import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.1.0"
    id("org.jetbrains.intellij.platform") version "2.16.0"
}

group = "com.qrow"
version = "1.0.0"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        // Build against the PyCharm installed on this machine — no large download.
        // To build against a different IDE, change this path (or swap to e.g.
        // `pycharmCommunity("2025.3")` to let Gradle download it).
        local("C:/Program Files/JetBrains/PyCharm 2025.3")
    }
}

intellijPlatform {
    // Skip the slow/headless searchable-options build; not needed for this plugin.
    buildSearchableOptions = false

    pluginConfiguration {
        ideaVersion {
            sinceBuild = "243"
            // Unbounded upper limit so IDE updates don't disable the plugin.
            untilBuild = provider { null }
        }
    }

    // Run the JetBrains Plugin Verifier against the lowest supported IDE (build 243).
    pluginVerification {
        ides {
            create(IntelliJPlatformType.PyCharmCommunity, "2024.3")
        }
    }

    // Author signature (your own self-signed key). Required by Marketplace.
    signing {
        certificateChainFile = file("certs/chain.crt")
        privateKeyFile = file("certs/private.pem")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    // Token-based upload for future releases (`publishPlugin` task).
    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}
