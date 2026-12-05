// Conventions shared by every Sonorune module: Java toolchain, compiler settings, test stack,
// and quality checks (Spotless formatting, SpotBugs, JaCoCo coverage).
//
// `./gradlew check` (and therefore `./gradlew build`) runs all of them.

import com.github.spotbugs.snom.Confidence
import com.github.spotbugs.snom.Effort
import com.github.spotbugs.snom.SpotBugsTask

plugins {
    java
    jacoco
    id("com.diffplug.spotless")
    id("com.github.spotbugs")
}

val libs = the<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()
fun version(alias: String) = libs.findVersion(alias).get().requiredVersion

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

// ---------------------------------------------------------------------------------------------
// Tests
// ---------------------------------------------------------------------------------------------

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
    finalizedBy(tasks.named("jacocoTestReport"))
}

// ---------------------------------------------------------------------------------------------
// Coverage: reports only, no minimum threshold (coverage is an indicator, not a target).
// ---------------------------------------------------------------------------------------------

jacoco {
    toolVersion = version("jacoco")
}

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.named("test"))
    reports {
        xml.required = true
        html.required = true
    }
}

// ---------------------------------------------------------------------------------------------
// Formatting: google-java-format, AOSP style (4-space indent). Fix with `./gradlew spotlessApply`.
// ---------------------------------------------------------------------------------------------

spotless {
    java {
        target("src/*/java/**/*.java")
        googleJavaFormat(version("google-java-format")).aosp().reflowLongStrings()
        formatAnnotations()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

// ---------------------------------------------------------------------------------------------
// Static analysis: SpotBugs on production code. Fails the build on findings.
// Suppressions go in config/spotbugs/exclude.xml with a comment explaining why.
// ---------------------------------------------------------------------------------------------

spotbugs {
    toolVersion = version("spotbugs")
    effort = Effort.MAX
    reportLevel = Confidence.MEDIUM
    ignoreFailures = false
    excludeFilter = rootProject.file("config/spotbugs/exclude.xml")
}

tasks.withType<SpotBugsTask>().configureEach {
    reports.create("html") { required = true }
}

// Test code is not analysed: mocks and fixtures produce noise without catching real bugs.
tasks.named("spotbugsTest") {
    enabled = false
}
