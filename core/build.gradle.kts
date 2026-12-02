plugins {
    id("sonorune.java-conventions")
}

// core holds the domain and application layers. It must NOT depend on JavaFX, JDBC/SQLite,
// Jackson, HTTP libraries, or any other module. Only the SLF4J API is allowed.
// See docs/decisions/0001-module-boundaries.md.
dependencies {
    implementation(libs.slf4j.api)
}
