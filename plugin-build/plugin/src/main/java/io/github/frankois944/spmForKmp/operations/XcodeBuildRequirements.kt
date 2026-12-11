package io.github.frankois944.spmForKmp.operations

import io.github.frankois944.spmForKmp.utils.compareVersions

/**
 * The oldest Kotlin the `xcodebuild` build system works with.
 *
 * With older ones, cinterop cannot import what xcodebuild built: it stops on a redefinition of the
 * module of a binary dependency, whose `include/module.modulemap` xcodebuild copies into the
 * products directory.
 */
internal const val XCODEBUILD_MIN_KOTLIN_VERSION: String = "2.4.0"

/**
 * Why the `xcodebuild` build system cannot run with this Kotlin, or `null` when it can.
 *
 * @param kotlinVersion the version of the Kotlin Gradle plugin applied to the project
 */
internal fun xcodebuildRequirementsError(kotlinVersion: String): String? {
    if (compareVersions(kotlinVersion, XCODEBUILD_MIN_KOTLIN_VERSION) >= 0) return null
    return "spmForKmp: the xcodebuild build system needs Kotlin $XCODEBUILD_MIN_KOTLIN_VERSION or later, " +
        "found Kotlin $kotlinVersion. Upgrade Kotlin, or build with `native` or `swiftbuild` " +
        "(the `buildSystem` DSL or the `spmforkmp.buildSystem` Gradle property)."
}
