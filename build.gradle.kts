plugins {
    id("java")
    id("com.github.johnrengelman.shadow") version "8.1.1"
}

group = "burp.techstackrecorder"
version = "1.0.0"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    // Montoya API - provided by Burp at runtime, not bundled into the jar.
    compileOnly("net.portswigger.burp.extensions:montoya-api:2026.4")
}

tasks.test {
    useJUnitPlatform()
}

tasks.shadowJar {
    archiveBaseName.set("tech-stack-recorder")
    archiveClassifier.set("")
    archiveVersion.set("")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
