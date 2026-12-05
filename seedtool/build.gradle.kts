import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Developer tool: builds app/src/main/assets/seed/seed.json.gz from the NPO chart API.
// Run with: ./gradlew :seedtool:run
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

application {
    mainClass.set("nl.agroqirax.top2000.seedtool.MainKt")
}

dependencies {
    implementation(project(":core"))
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
