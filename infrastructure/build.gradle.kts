plugins {
    id("sonorune.java-conventions")
}

// infrastructure implements core's ports (SQLite, Web Scrobbler receiver, artwork, filesystem).
// It must NOT depend on app or JavaFX.
dependencies {
    implementation(project(":core"))
    implementation(libs.slf4j.api)

    // Database (ADR 0003). Our code calls Flyway's API directly, so it is `implementation`.
    implementation(libs.flyway.core)
    // The SQLite JDBC driver is only used through java.sql interfaces and found at runtime from
    // the "jdbc:sqlite:" URL, so no code compiles against it: `runtimeOnly` (tests included).
    runtimeOnly(libs.sqlite.jdbc)

    // Parses Web Scrobbler's JSON payloads into records (ADR 0009). Only the webscrobbler.parser
    // package uses it; core never sees JSON.
    implementation(libs.jackson.databind)
}
