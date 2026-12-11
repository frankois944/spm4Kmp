package io.github.frankois944.spmForKmp.operations

import org.gradle.api.logging.Logger
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/**
 * What `xcodebuild` may see of the environment.
 *
 * xcodebuild turns every environment variable into a build setting. Gradle often runs from a build
 * phase of the Xcode project consuming the plugin, whose environment carries that project's own
 * settings — `CONFIGURATION_BUILD_DIR`, `SYMROOT`, `OBJROOT` and the like — and passing them on
 * would build the package into the app's directories. Only what the tools need to run is kept.
 */
internal fun xcodebuildEnvironment(
    source: Map<String, String>,
    toolchain: String?,
): Map<String, String> =
    buildMap {
        source.forEach { (name, value) ->
            if (name in XCODEBUILD_ENVIRONMENT || name.startsWith("LC_")) {
                put(name, value)
            }
        }
        toolchain?.let { put("TOOLCHAINS", it) }
    }

private val XCODEBUILD_ENVIRONMENT =
    setOf(
        "PATH",
        "HOME",
        "USER",
        "LOGNAME",
        "SHELL",
        "TMPDIR",
        "LANG",
        "DEVELOPER_DIR",
        "TOOLCHAINS",
        "SSH_AUTH_SOCK",
        "__CF_USER_TEXT_ENCODING",
        "http_proxy",
        "https_proxy",
        "no_proxy",
        "HTTP_PROXY",
        "HTTPS_PROXY",
        "NO_PROXY",
    )

/**
 * The objects to archive into the static library of the package.
 *
 * Xcode compiles each target of the graph into a single `<Target>.o` in the products directory,
 * and does not link a static library product at all. Those objects are exactly what
 * `swift build --build-system swiftbuild` archives into `lib<Product>.a`.
 *
 * Sorted, so the same build yields the same archive and the checksum the cinterop definition
 * carries only changes when the code does.
 *
 * On macOS, the tools a package builds for the host — the libraries a macro depends on — share
 * the products directory with the package, and are archived along with it. The linker only loads
 * the members something refers to, so they cost space, not correctness.
 */
internal fun staticLibraryObjects(productsDirectory: File): List<File> =
    productsDirectory
        .listFiles { file -> file.isFile && file.extension == "o" }
        .orEmpty()
        .sortedBy { it.name }

/**
 * Archives [objects] into the static library [output], deterministically (`-D`), so an unchanged
 * build produces a byte-identical archive.
 */
internal fun ExecOperations.archiveStaticLibrary(
    objects: List<File>,
    output: File,
    logger: Logger,
) {
    val args =
        buildList {
            add("--sdk")
            add("macosx")
            add("libtool")
            add("-static")
            add("-D")
            add("-no_warning_for_no_symbols")
            add("-o")
            add(output.absolutePath)
            objects.forEach { add(it.absolutePath) }
        }
    Files.deleteIfExists(output.toPath())
    val standardOutput = ByteArrayOutputStream()
    val errorOutput = ByteArrayOutputStream()
    exec {
        it.executable = "xcrun"
        it.args = args
        it.standardOutput = standardOutput
        it.errorOutput = errorOutput
        it.isIgnoreExitValue = true
    }.also {
        logger.printExecLogs(
            "archiveStaticLibrary",
            args,
            it.exitValue != 0,
            standardOutput,
            errorOutput,
        )
    }
}
