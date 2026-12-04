import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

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

val windowsIcon by tasks.registering(WindowsIconTask::class) {
    group = "packaging"
    description = "Builds the Windows icon (.ico) from images/logo.png."
    logo.set(layout.projectDirectory.file("src/main/resources/images/logo.png"))
    icon.set(layout.buildDirectory.file("packaging/sonorune.ico"))
}

