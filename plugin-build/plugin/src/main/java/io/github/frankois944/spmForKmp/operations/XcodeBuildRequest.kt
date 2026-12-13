package io.github.frankois944.spmForKmp.operations

import io.github.frankois944.spmForKmp.config.AppleCompileTarget

/**
 * One `xcodebuild build` of the package for one target.
 *
 * [derivedDataPath] is the target's own scratch directory and [clonedSourcePackagesDir] the
 * directory `swift package resolve` resolved the dependencies into, which xcodebuild reads in
 * place rather than resolving again.
 */
internal data class XcodeBuildRequest(
    val scheme: String,
    val target: AppleCompileTarget,
    val osVersion: String?,
    val debug: Boolean,
    val derivedDataPath: String,
    val clonedSourcePackagesDir: String,
    val toolchain: String? = null,
    val packageCachePath: String? = null,
    val jobs: Int = Runtime.getRuntime().availableProcessors(),
)

/**
 * The arguments to give `xcrun` to build [XcodeBuildRequest], mirroring what the plugin asks of
 * `swift build`.
 *
 * - the resolution is read as is: no fetching, and no version other than the resolved ones;
 * - a generic destination narrowed down by `ARCHS`, as `--triple` names a single architecture;
 * - the deployment target as a build setting, which applies to every target of the graph the way
 *   the version in the triple does;
 * - no index store, no debug information, no code signing: the plugin signs what it embeds
 *   itself, see the `CopyPackageResources` task.
 */
internal fun XcodeBuildRequest.arguments(): List<String> =
    buildList {
        add("xcodebuild")
        add("build")
        add("-quiet")
        add("-scheme")
        add(scheme)
        add("-destination")
        add(target.xcodeDestination())
        add("-configuration")
        add(if (debug) "Debug" else "Release")
        add("-derivedDataPath")
        add(derivedDataPath)
        add("-clonedSourcePackagesDirPath")
        add(clonedSourcePackagesDir)
        add("-disableAutomaticPackageResolution")
        add("-onlyUsePackageVersionsFromResolvedFile")
        add("-skipPackagePluginValidation")
        add("-skipMacroValidation")
        add("-jobs")
        add(jobs.toString())
        toolchain?.let {
            add("-toolchain")
            add(it)
        }
        packageCachePath?.let {
            add("-packageCachePath")
            add(it)
        }
        add("ARCHS=${target.arch()}")
        add("ONLY_ACTIVE_ARCH=NO")
        osVersion?.takeIf { it.isNotBlank() }?.let {
            add("${target.deploymentTargetSettingName()}=$it")
        }
        add("COMPILER_INDEX_STORE_ENABLE=NO")
        add("GCC_GENERATE_DEBUGGING_SYMBOLS=NO")
        add("CODE_SIGNING_ALLOWED=NO")
    }
