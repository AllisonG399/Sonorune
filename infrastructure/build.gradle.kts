plugins {
    id("sonorune.java-conventions")
}

// infrastructure implements core's ports (SQLite, Web Scrobbler receiver, artwork, filesystem).
// It must NOT depend on app or JavaFX.
dependencies {
    implementation(project(":core"))
    implementation(libs.slf4j.api)
}
