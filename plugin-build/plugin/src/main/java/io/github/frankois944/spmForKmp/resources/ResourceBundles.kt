package io.github.frankois944.spmForKmp.resources

import java.io.File

/**
 * The resource bundles of a products directory, as glob patterns relative to it: the bundles
 * SwiftPM builds for the package's targets, and those shipped inside a framework.
 *
 * [findResourceBundles] lists the same bundles; these patterns let a task track their content
 * without walking the rest of the products directory.
 */
internal val RESOURCE_BUNDLE_PATTERNS: List<String> =
    listOf(
        "*.bundle/**",
        "*.framework/*.bundle/**",
    )

/**
 * The resource bundles found in [builtDirectory], the products directory of a target.
 *
 * Each target of the package with resources gets a `<Package>_<Target>.bundle` there, and the
 * frameworks of the binary dependencies may carry bundles of their own.
 */
internal fun findResourceBundles(builtDirectory: File): List<File> =
    buildList {
        builtDirectory
            .listFiles { file -> file.extension == "bundle" }
            ?.let(::addAll)
        builtDirectory
            .listFiles { file -> file.extension == "framework" }
            ?.forEach { framework ->
                framework
                    .listFiles { file -> file.extension == "bundle" }
                    ?.let(::addAll)
            }
    }
