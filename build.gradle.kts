plugins {
    java
}

group = "dev.vasuvo.vows"
version = "1.0.1"
description = "Vows - Per-player PvP opt-in with vow roleplay flavor"

java {
    // Paper 26.x requires a Java 25 toolchain (auto-provisioned via foojay resolver in settings).
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Paper 26.2 — the Minecraft 26.2-era release (post-1.21.11 year-based versioning scheme).
    compileOnly("io.papermc.paper:paper-api:26.2.build.60-beta")
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }
    processResources {
        val props = mapOf("version" to version)
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
    jar {
        archiveBaseName.set("Vows")
    }
}
