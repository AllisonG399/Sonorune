plugins {
    id("sonorune.java-conventions")
    application
    alias(libs.plugins.javafx)
}

// app is the presentation layer and composition root: it is the only module that sees
// both core and infrastructure, and the only module that uses JavaFX.
dependencies {
    implementation(project(":core"))
    implementation(project(":infrastructure"))
    implementation(libs.slf4j.api)
    runtimeOnly(libs.logback.classic)
}

javafx {
    version = libs.versions.javafx.get()
    modules("javafx.controls", "javafx.fxml")
}

application {
    mainClass = "com.sonorune.app.Launcher"
}

// The version from gradle.properties goes into the program (ADR 0018), so the window and the log
// can show it, both with ./gradlew :app:run and in the installed app.
tasks.processResources {
    val appVersion = project.version.toString()
    inputs.property("version", appVersion)
    filesMatching("sonorune-version.properties") {
        expand("version" to appVersion)
    }
}
