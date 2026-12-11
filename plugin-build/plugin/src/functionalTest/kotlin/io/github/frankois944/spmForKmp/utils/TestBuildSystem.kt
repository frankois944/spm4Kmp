package io.github.frankois944.spmForKmp.utils

import java.io.File

/**
 * The build system the suite is running against, set by the `functionalTest` task from
 * `-Pspmforkmp.testBuildSystem`.
 *
 * They lay the scratch directory out differently, so a test asserting on what was built has to
 * ask which one produced it.
 */
object TestBuildSystem {
    private val value: String
        get() = System.getProperty("spmForKmp.testBuildSystem").orEmpty()

    /** The build system to pass to `spmforkmp.buildSystem`, or `null` to keep the plugin's default. */
    val gradleValue: String?
        get() = value.ifEmpty { null }

    val isSwiftBuild: Boolean
        get() = value.equals("swiftbuild", ignoreCase = true)

    val isXcodeBuild: Boolean
        get() = value.equals("xcodebuild", ignoreCase = true)

    /**
     * Whether the Swift Build engine built the package, driven by SwiftPM or by xcodebuild: both
     * produce the same modules, and need a scratch directory per target.
     */
    val usesSwiftBuildEngine: Boolean
        get() = isSwiftBuild || isXcodeBuild

    /** Where the dependencies are resolved into, relative to the package scratch directory. */
    fun resolveDir(scratchDir: File): File = if (usesSwiftBuildEngine) scratchDir.resolve("shared") else scratchDir

    /**
     * Where a target is built, relative to the package scratch directory.
     *
     * `native` writes `<triple>/<mode>` inside a shared scratch directory; `swiftbuild` needs one
     * scratch directory per target and writes `out/Products/<Config>-<sdk>` inside it, and
     * `xcodebuild` writes `Build/Products/<Config>-<sdk>` inside its own.
     */
    fun targetBuildDir(
        scratchDir: File,
        targetName: String,
        triple: String,
        configuration: String,
        sdk: String,
    ): File =
        if (usesSwiftBuildEngine) {
            scratchDir
                .resolve(targetName)
                .resolve(if (isXcodeBuild) "Build/Products" else "out/Products")
                .resolve("${configuration.replaceFirstChar { it.uppercase() }}-$sdk")
        } else {
            scratchDir.resolve(triple).resolve(configuration)
        }
}
