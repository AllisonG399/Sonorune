import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.maven.MavenModule
import org.gradle.maven.MavenPomArtifact
import org.w3c.dom.Element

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

// --- Packaging (ADR 0018) ---

/**
 * Builds the Windows icon (.ico) from the logo, with every size Windows shows (16 to 256 px), in
 * the standard layout: 32-bit bitmaps with transparency up to 128 px, and PNG for 256 px. (Older
 * parts of Windows can't read PNG for the smaller sizes.) Small sizes are shrunk in halving steps,
 * so they stay clean.
 */
abstract class WindowsIconTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val logo: RegularFileProperty

    @get:OutputFile
    abstract val icon: RegularFileProperty

    @TaskAction
    fun write() {
        val source = ImageIO.read(logo.get().asFile)
            ?: throw GradleException("The logo isn't a readable image: ${logo.get().asFile}")
        val sizes = listOf(16, 24, 32, 48, 64, 128, 256)
        val pngs = sizes.map { size ->
            val image = shrink(source, size)
            if (size >= 256) png(image) else bitmap(image)
        }
        // ICO layout: a 6-byte header, one 16-byte entry per image, then the images.
        val header = ByteBuffer.allocate(6 + 16 * sizes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
        header.putShort(0).putShort(1).putShort(sizes.size.toShort())
        var offset = 6 + 16 * sizes.size
        sizes.forEachIndexed { i, size ->
            val side = if (size >= 256) 0 else size // 0 means 256
            header.put(side.toByte()).put(side.toByte()).put(0).put(0)
            header.putShort(1).putShort(32)
            header.putInt(pngs[i].size).putInt(offset)
            offset += pngs[i].size
        }
        icon.get().asFile.outputStream().use { out ->
            out.write(header.array())
            pngs.forEach { out.write(it) }
        }
    }

    private fun png(image: BufferedImage): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }

    /** A 32-bit icon bitmap: a BITMAPINFOHEADER, BGRA pixels bottom-up, then a 1-bit mask. */
    private fun bitmap(image: BufferedImage): ByteArray {
        val size = image.width
        val maskRow = ((size + 31) / 32) * 4
        val buffer = ByteBuffer.allocate(40 + size * size * 4 + maskRow * size)
            .order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(40).putInt(size).putInt(size * 2) // height counts pixels and mask
        buffer.putShort(1).putShort(32).putInt(0).putInt(size * size * 4)
        buffer.putInt(0).putInt(0).putInt(0).putInt(0)
        for (y in size - 1 downTo 0) {
            for (x in 0 until size) {
                val argb = image.getRGB(x, y)
                buffer.put((argb and 0xFF).toByte()) // blue
                buffer.put((argb shr 8 and 0xFF).toByte()) // green
                buffer.put((argb shr 16 and 0xFF).toByte()) // red
                buffer.put((argb ushr 24).toByte()) // alpha
            }
        }
        for (y in size - 1 downTo 0) { // mask: 1 = transparent, for old renderers
            val row = ByteArray(maskRow)
            for (x in 0 until size) {
                if (image.getRGB(x, y) ushr 24 == 0) {
                    row[x / 8] = (row[x / 8].toInt() or (0x80 shr (x % 8))).toByte()
                }
            }
            buffer.put(row)
        }
        return buffer.array()
    }

    private fun shrink(source: BufferedImage, size: Int): BufferedImage {
        var image = source
        while (image.width / 2 >= size) {
            image = resize(image, image.width / 2)
        }
        return resize(image, size)
    }

    private fun resize(image: BufferedImage, size: Int): BufferedImage {
        val result = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = result.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(image, 0, 0, size, size, null)
        } finally {
            g.dispose()
        }
        return result
    }
}

val windowsIcon = tasks.register<WindowsIconTask>("windowsIcon") {
    group = "packaging"
    description = "Builds the Windows icon (.ico) from images/logo.png."
    logo.set(layout.projectDirectory.file("src/main/resources/images/logo.png"))
    icon.set(layout.buildDirectory.file("packaging/sonorune.ico"))
}

// The installer's version: MSI needs plain numbers, so a -SNAPSHOT suffix is dropped.
val packageVersion = project.version.toString().removeSuffix("-SNAPSHOT")
val packagingDir = layout.buildDirectory.dir("jpackage")

// --- Third-party notices (ADR 0018) ---

/** What a library's POM says about it, with what it inherits from its parent POMs. */
data class PomInfo(val name: String?, val url: String?, val licenses: List<Pair<String, String?>>)

/** A bundled library and the notices that go with it. */
data class BundledLibrary(
    val coordinates: String,
    val version: String,
    val pom: PomInfo,
    val texts: List<Pair<String, String>>, // where the text came from, and the text
)

// The POM file of group:artifact:version, from the same repositories as the build.
fun pomFile(coordinates: String): File? {
    val (group, module, version) = coordinates.split(":")
    return dependencies.createArtifactResolutionQuery()
        .forModule(group, module, version)
        .withArtifacts(MavenModule::class.java, MavenPomArtifact::class.java)
        .execute().resolvedComponents
        .flatMap { it.getArtifacts(MavenPomArtifact::class.java) }
        .filterIsInstance<ResolvedArtifactResult>()
        .firstOrNull()?.file
}

/** Reads a POM and its parents: the nearest name, project URL, and licenses win. */
fun readPom(coordinates: String): PomInfo {
    var name: String? = null
    var url: String? = null
    var licenses: List<Pair<String, String?>> = emptyList()
    var next: String? = coordinates
    var first = true
    while (next != null) {
        val file = pomFile(next) ?: throw GradleException("No POM found for $next")
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val root = factory.newDocumentBuilder().parse(file).documentElement
        fun child(parent: Element, tag: String): Element? {
            val nodes = parent.childNodes
            return (0 until nodes.length).map { nodes.item(it) }
                .filterIsInstance<Element>().firstOrNull { it.tagName == tag }
        }
        fun text(parent: Element, tag: String): String? =
            child(parent, tag)?.textContent?.trim()?.takeIf { it.isNotEmpty() && "\${" !in it }
        if (first) name = text(root, "name") // a parent's name is another project's
        if (url == null) url = text(root, "url")
        if (licenses.isEmpty()) {
            val list = child(root, "licenses")
            if (list != null) {
                val nodes = list.getElementsByTagName("license")
                licenses = (0 until nodes.length).map { nodes.item(it) as Element }
                    .mapNotNull { l -> text(l, "name")?.let { it to text(l, "url") } }
            }
        }
        next = child(root, "parent")?.let { p ->
            listOf("groupId", "artifactId", "version").map { text(p, it) }
                .takeIf { parts -> parts.all { it != null } }?.joinToString(":")
        }
        first = false
    }
    return PomInfo(name, url, licenses)
}

val noticeName = Regex("(LICENSE|NOTICE|COPYING)([._-][^/]*)?")

/** The license and notice files a jar carries, such as META-INF/LICENSE and META-INF/NOTICE. */
fun noticesInJar(jar: File): List<Pair<String, String>> =
    ZipFile(jar).use { zip ->
        zip.entries().asSequence()
            .filter { !it.isDirectory }
            .filter { noticeName.matches(it.name.substringAfterLast('/')) }
            .filter { !it.name.endsWith(".class") }
            .sortedBy { it.name }
            .map { "${jar.name}!/${it.name}" to zip.getInputStream(it).readBytes().toString(Charsets.UTF_8) }
            .toList()
    }

val noticesSources = layout.projectDirectory.dir("src/packaging/notices")
val noticesFile = layout.buildDirectory.file("packaging/THIRD-PARTY-NOTICES.md")
val noticesInRepository = rootProject.layout.projectDirectory.file("THIRD-PARTY-NOTICES.md")

/**
 * Writes THIRD-PARTY-NOTICES.md: every library in the installed app with its version, license,
 * project page, and license and notice texts, from the libraries' own POMs and jars, plus the
 * hand-kept texts in src/packaging/notices for jars that carry none. Fails if a library has no
 * notice at all. Also updates the copy in the repository.
 */
val thirdPartyNotices = tasks.register("thirdPartyNotices") {
    group = "packaging"
    description = "Generates THIRD-PARTY-NOTICES.md from the bundled libraries' metadata."
    val runtime = configurations.runtimeClasspath
    val javaHome = jdk21
    inputs.files(runtime)
    inputs.dir(noticesSources)
    inputs.property("version", packageVersion)
    outputs.file(noticesFile)
    outputs.file(noticesInRepository)
    doLast {
        val sources = noticesSources.asFile
        val libraries = runtime.get().incoming.artifacts.artifacts
            .mapNotNull { artifact ->
                val id = artifact.id.componentIdentifier
                if (id !is ModuleComponentIdentifier) {
                    return@mapNotNull null // Sonorune's own modules
                }
                val coordinates = "${id.group}:${id.module}:${id.version}"
                val handKept = listOf("${id.group}.${id.module}.txt", "${id.group}.txt")
                    .map { File(sources, it) }.firstOrNull { it.isFile }
                    ?.let { listOf("src/packaging/notices/${it.name}" to it.readText()) }
                    .orEmpty()
                val texts = noticesInJar(artifact.file) + handKept
                if (texts.isEmpty()) {
                    throw GradleException(
                        "$coordinates carries no license or notice file. Add its upstream" +
                            " license text as app/src/packaging/notices/${id.group}.txt (see the" +
                            " README there).")
                }
                BundledLibrary("${id.group}:${id.module}", id.version, readPom(coordinates), texts)
            }
            .sortedBy { it.coordinates }

        val release = javaHome.get().file("release").asFile.readLines()
            .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 } }
            .associate { (key, value) -> key to value.trim('"') }
        val runtimeVersion = release["JAVA_RUNTIME_VERSION"] ?: release["JAVA_VERSION"] ?: "21"
        val runtimeVendor = release["IMPLEMENTOR"] ?: "OpenJDK"

        fun licenseText(pom: PomInfo) = pom.licenses.joinToString(", or ") { (name, url) ->
            if (url != null) "[$name]($url)" else name
        }.ifEmpty { "see the texts below" }

        val out = StringBuilder()
        out.append("# Third-party notices\n\n")
        out.append("Sonorune $packageVersion includes the open-source software listed here. Each part")
        out.append(" keeps its own license. Sonorune's own code is under the MIT license ([LICENSE](LICENSE)).\n\n")
        out.append("This file is generated by `./gradlew :app:thirdPartyNotices` from the libraries'")
        out.append(" own metadata (ADR 0018); don't edit it by hand. The installed app has a copy in")
        out.append(" `C:\\Program Files\\Sonorune\\app\\THIRD-PARTY-NOTICES.txt`, opened from Settings.\n\n")
        out.append("## Summary\n\n| Library | Version | License |\n|---|---|---|\n")
        out.append("| Java runtime ($runtimeVendor) | $runtimeVersion | GPL 2.0 with the Classpath Exception |\n")
        libraries.forEach { lib ->
            val licenses = lib.pom.licenses.joinToString(" or ") { it.first }.ifEmpty { "see below" }
            val name = lib.pom.name?.takeIf { it != lib.coordinates }
                ?.let { "$it (`${lib.coordinates}`)" } ?: "`${lib.coordinates}`"
            out.append("| $name | ${lib.version} | $licenses |\n")
        }
        out.append("\n## Java runtime\n\n")
        out.append("Sonorune ships its own Java runtime: $runtimeVendor $runtimeVersion, trimmed with")
        out.append(" `jlink`. It is licensed under the GNU General Public License, version 2, with the")
        out.append(" Classpath Exception (https://openjdk.org/legal/gplv2+ce.html). Its license and the")
        out.append(" notices of the code it includes are in the installed app's `runtime\\legal` folder,")
        out.append(" one folder per Java module.\n")
        val seen = mutableMapOf<String, String>() // a text, normalised -> the library it came with
        libraries.forEach { lib ->
            val title = "${lib.pom.name?.takeIf { it != lib.coordinates } ?: lib.coordinates.substringAfter(':')} ${lib.version}"
            out.append("\n## $title\n\n")
            out.append("- Maven: `${lib.coordinates}:${lib.version}`\n")
            lib.pom.url?.let { out.append("- Project: $it\n") }
            out.append("- License: ${licenseText(lib.pom)}\n")
            lib.texts.forEach { (source, text) ->
                val key = text.replace(Regex("\\s+"), " ").trim()
                val first = seen[key]
                if (first != null) {
                    out.append("\n`$source`: the same text as under $first.\n")
                } else {
                    seen[key] = title
                    val fence = if ("```" in text) "~~~~" else "```"
                    out.append("\n`$source`:\n\n${fence}text\n")
                    out.append(text.replace("\r\n", "\n").trimEnd()).append("\n$fence\n")
                }
            }
        }
        val content = out.toString()
        noticesFile.get().asFile.apply { parentFile.mkdirs() }.writeText(content)
        noticesInRepository.asFile.writeText(content)
    }
}

/** Sonorune's jars and every library it needs at runtime (JavaFX's Windows jars included). */
val jpackageInput = tasks.register<Sync>("jpackageInput") {
    group = "packaging"
    description = "Collects Sonorune's jars and libraries, and the third-party notices, for jpackage."
    from(tasks.jar)
    from(configurations.runtimeClasspath)
    // A .txt copy, so Windows opens it in Notepad from the Settings link.
    dependsOn(thirdPartyNotices)
    from(noticesFile) { rename { "THIRD-PARTY-NOTICES.txt" } }
    into(packagingDir.map { it.dir("input") })
}

/**
 * The JDK modules in Sonorune's own Java runtime. The first ones are what `jdeps` finds in the
 * jars (`jdeps --ignore-missing-deps --print-module-deps --multi-release 21 *.jar` in
 * build/jpackage/input); the rest are loaded indirectly, where jdeps can't see them.
 */
val runtimeModules = listOf(
    // Found by jdeps:
    "java.base", "java.desktop", "java.net.http", "java.scripting", "java.sql",
    "jdk.httpserver", "jdk.jfr", "jdk.net", "jdk.security.auth", "jdk.unsupported",
    // Loaded indirectly:
    "jdk.crypto.ec", // elliptic-curve TLS for HTTPS (GitHub, covers): a security provider
    "jdk.zipfs", // reading resources inside jars as a file system (Flyway's migrations)
    "java.naming", // logback looks up optional JNDI classes while configuring itself
    "java.management", // logback's and Flyway's optional management (JMX) support
)

val windowsOnly = providers.systemProperty("os.name").map { it.startsWith("Windows") }
val jdk21 = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    .map { it.metadata.installationPath }

// jlink refuses to write into a folder that exists, and Gradle creates a task's output folder
// before it runs: so the task's output is the parent, and jlink creates "runtime" inside it.
val cleanRuntime = tasks.register<Delete>("cleanRuntime") {
    delete(packagingDir.map { it.dir("jlink") })
}

/** A Java runtime trimmed to the modules above, so the installer stays small. */
val jlinkRuntime = tasks.register<Exec>("jlinkRuntime") {
    group = "packaging"
    description = "Builds Sonorune's trimmed Java runtime with jlink."
    dependsOn(cleanRuntime)
    onlyIf("packaging runs on Windows") { windowsOnly.get() }
    val output = packagingDir.map { it.dir("jlink") }
    inputs.property("modules", runtimeModules)
    outputs.dir(output)
    executable(jdk21.map { it.file("bin/jlink.exe").asFile.absolutePath }.get())
    args(
        "--add-modules", runtimeModules.joinToString(","),
        "--strip-debug", "--no-header-files", "--no-man-pages",
        "--compress=zip-6",
        "--output", output.get().dir("runtime").asFile.absolutePath,
    )
}

val cleanImage = tasks.register<Delete>("cleanImage") {
    delete(packagingDir.map { it.dir("image") })
}

/** The ready-to-run app folder: Sonorune.exe, its runtime, and its jars. */
val jpackageImage = tasks.register<Exec>("jpackageImage") {
    group = "packaging"
    description = "Builds the Sonorune app folder with jpackage (Windows)."
    dependsOn(cleanImage, jpackageInput, jlinkRuntime, windowsIcon)
    onlyIf("packaging runs on Windows") { windowsOnly.get() }
    val input = packagingDir.map { it.dir("input") }
    val output = packagingDir.map { it.dir("image") }
    inputs.dir(input)
    inputs.dir(packagingDir.map { it.dir("jlink") })
    inputs.property("version", packageVersion)
    outputs.dir(output)
    executable(jdk21.map { it.file("bin/jpackage.exe").asFile.absolutePath }.get())
    args(
        "--type", "app-image",
        "--name", "Sonorune",
        "--input", input.get().asFile.absolutePath,
        "--main-jar", tasks.jar.get().archiveFileName.get(),
        "--main-class", "com.sonorune.app.Launcher",
        "--runtime-image", packagingDir.get().dir("jlink/runtime").asFile.absolutePath,
        "--icon", windowsIcon.get().icon.get().asFile.absolutePath,
        "--app-version", packageVersion,
        "--vendor", "Allison Golden",
        "--copyright", "Copyright (c) 2026 Allison Golden",
        "--description", "Sonorune: your music listening history, kept on your computer",
        "--java-options", "-Dfile.encoding=UTF-8",
        "--dest", output.get().asFile.absolutePath,
    )
}

val cleanInstaller = tasks.register<Delete>("cleanInstaller") {
    delete(packagingDir.map { it.dir("installer") })
}

/**
 * The Windows installer (ADR 0018): for all users, into C:\Program Files\Sonorune, well apart from
 * each user's data folder (%LOCALAPPDATA%\Sonorune), with a fixed upgrade code so newer versions
 * update in place. Needs the WiX Toolset 3.14.
 */
val jpackageMsi = tasks.register<Exec>("jpackageMsi") {
    group = "packaging"
    description = "Builds the Sonorune MSI installer with jpackage and WiX 3.14 (Windows)."
    dependsOn(cleanInstaller, jpackageImage)
    onlyIf("packaging runs on Windows") { windowsOnly.get() }
    val output = packagingDir.map { it.dir("installer") }
    inputs.dir(packagingDir.map { it.dir("image") })
    outputs.dir(output)
    executable(jdk21.map { it.file("bin/jpackage.exe").asFile.absolutePath }.get())
    args(
        "--type", "msi",
        "--app-image", packagingDir.get().dir("image/Sonorune").asFile.absolutePath,
        "--name", "Sonorune",
        "--app-version", packageVersion,
        "--vendor", "Allison Golden",
        "--copyright", "Copyright (c) 2026 Allison Golden",
        "--description", "Sonorune: your music listening history, kept on your computer",
        "--about-url", "https://github.com/AllisonG399/Sonorune",
        "--license-file", rootProject.file("LICENSE").absolutePath,
        // Program Files (Windows asks for permission once per install or update). A per-user
        // install to %LOCALAPPDATA%\Programs\Sonorune fails Windows Installer's ICE64 check with
        // jpackage 21, which doesn't register the in-between "Programs" folder (ADR 0018).
        "--install-dir", "Sonorune",
        // Never change: it is how Windows knows a newer Sonorune replaces the installed one.
        "--win-upgrade-uuid", "6696b4f3-9458-4f6c-b0b1-f6d8c889acb5",
        "--win-menu", "--win-menu-group", "Sonorune",
        "--win-shortcut",
        "--dest", output.get().asFile.absolutePath,
        "--verbose", // WiX's messages, for when a check fails (also in the release workflow's log)
    )
}

