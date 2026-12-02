// Conventions shared by every Sonorune module: Java toolchain, compiler settings, and test stack.

plugins {
    java
}

val libs = the<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all")
}

// Mockito needs to be attached as a Java agent on JDK 21+ (dynamic agent loading is deprecated).
val mockitoAgent = configurations.create("mockitoAgent")

dependencies {
    testImplementation(platform(lib("junit-bom")))
    testImplementation(lib("junit-jupiter"))
    testImplementation(lib("assertj-core"))
    testImplementation(lib("mockito-core"))
    testImplementation(lib("mockito-junit-jupiter"))
    testRuntimeOnly(lib("junit-platform-launcher"))
    mockitoAgent(lib("mockito-core")) { isTransitive = false }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${mockitoAgent.asPath}") })
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
