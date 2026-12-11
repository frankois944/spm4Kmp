package io.github.frankois944.spmForKmp.operations

import io.github.frankois944.spmForKmp.utils.compareVersions
import org.gradle.api.logging.Logger
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream

/**
 * The oldest Kotlin the `xcodebuild` build system works with.
 *
 * Older ones, on the Xcode they support (26 and before), fail to import what xcodebuild built:
 * the cinterop step stops on module redefinitions.
 */
internal const val XCODEBUILD_MIN_KOTLIN_VERSION: String = "2.4.0"

/** The oldest Xcode the `xcodebuild` build system works with. */
internal const val XCODEBUILD_MIN_XCODE_MAJOR: Int = 27

private val XCODE_VERSION_LINE = Regex("""^Xcode (\d+)(\.\d+)*""", RegexOption.MULTILINE)

/**
 * The version in the output of `xcodebuild -version`, such as `27.2` for `Xcode 27.2`, or `null`
 * when the output has none.
 */
internal fun parseXcodeVersion(output: String): String? =
    XCODE_VERSION_LINE
        .find(output)
        ?.value
        ?.removePrefix("Xcode ")

/**
 * Why the `xcodebuild` build system cannot run with this Kotlin and Xcode, or `null` when it can.
 *
 * @param kotlinVersion the version of the Kotlin Gradle plugin applied to the project
 * @param xcodeVersionOutput the output of `xcodebuild -version`
 */
internal fun xcodebuildRequirementsError(
    kotlinVersion: String,
    xcodeVersionOutput: String,
): String? {
    val xcodeVersion = parseXcodeVersion(xcodeVersionOutput)
    val xcodeMajor = xcodeVersion?.substringBefore('.')?.toIntOrNull()
    val found =
        buildList {
            if (compareVersions(kotlinVersion, XCODEBUILD_MIN_KOTLIN_VERSION) < 0) {
                add("Kotlin $kotlinVersion")
            }
            if (xcodeMajor == null || xcodeMajor < XCODEBUILD_MIN_XCODE_MAJOR) {
                add("Xcode ${xcodeVersion ?: "of an unknown version"}")
            }
        }
    if (found.isEmpty()) return null
    return "spmForKmp: the xcodebuild build system needs Kotlin $XCODEBUILD_MIN_KOTLIN_VERSION and " +
        "Xcode $XCODEBUILD_MIN_XCODE_MAJOR or later, found ${found.joinToString(" and ")}. " +
        "Upgrade them, or build with `native` or `swiftbuild` " +
        "(the `buildSystem` DSL or the `spmforkmp.buildSystem` Gradle property)."
}

/**
 * The output of `xcodebuild -version` for the Xcode that builds the package: the one of
 * `DEVELOPER_DIR` in [environment], else the one `xcode-select` points at.
 */
internal fun ExecOperations.xcodeVersionOutput(
    environment: Map<String, String>,
    logger: Logger,
): String {
    val args = listOf("xcodebuild", "-version")
    val standardOutput = ByteArrayOutputStream()
    val errorOutput = ByteArrayOutputStream()
    exec {
        it.executable = "xcrun"
        it.args = args
        it.setEnvironment(environment)
        it.standardOutput = standardOutput
        it.errorOutput = errorOutput
        it.isIgnoreExitValue = true
    }.also {
        logger.printExecLogs(
            "xcodeVersion",
            args,
            it.exitValue != 0,
            standardOutput,
            errorOutput,
        )
    }
    return standardOutput.toString()
}
