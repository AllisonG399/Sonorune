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

    // Keeps the GitHub card's token in the operating system's secure storage (ADR 0017). Only
    // the github package uses it, behind core's CardTokenStore port.
    implementation(libs.java.keyring)

    // "Start Sonorune when I sign in to Windows" (ADR 0018): reads and writes the user's Run
    // registry value. Only the startup package uses it.
    implementation(libs.jna.platform)
}

tasks.test {
    // The real-keyring check (ADR 0017) runs only when asked for: -PkeyringCheck
    // (add -PkeyringCheckKeep to leave its throwaway entry in place for a look).
    systemProperty("sonorune.keyringCheck", providers.gradleProperty("keyringCheck").isPresent.toString())
    systemProperty(
        "sonorune.keyringCheckKeep", providers.gradleProperty("keyringCheckKeep").isPresent.toString())
    // The real-registry check for start at login, with a throwaway value: -PstartupCheck
    systemProperty("sonorune.startupCheck", providers.gradleProperty("startupCheck").isPresent.toString())
}
