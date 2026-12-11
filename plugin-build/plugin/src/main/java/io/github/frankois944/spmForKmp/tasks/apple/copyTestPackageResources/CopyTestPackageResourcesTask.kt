@file:OptIn(ExperimentalPathApi::class)

package io.github.frankois944.spmForKmp.tasks.apple.copyTestPackageResources

import io.github.frankois944.spmForKmp.resources.RESOURCE_BUNDLE_PATTERNS
import io.github.frankois944.spmForKmp.resources.findResourceBundles
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileTree
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.konan.target.HostManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.OnErrorResult
import kotlin.io.path.copyToRecursively

/**
 * Puts a copy of a Kotlin/Native test executable next to the resource bundles of the Swift
 * packages it links, so that `Bundle.module` finds them when the test runs.
 *
 * The accessor the Swift Build engine generates for `Bundle.module` — under `swiftbuild` and
 * `xcodebuild` alike — looks for `<Package>_<Target>.bundle` in the resources of the main bundle,
 * in those of the framework holding the code, and next to the executable, and nowhere else. An
 * app gets the bundles from `CopyPackageResourcesTask`; a test executable runs from the link
 * task's output directory, where nothing puts them.
 *
 * Writing the bundles into that directory would make it an output of two tasks, so the
 * executable is copied instead, together with its dSYM, into a directory this task owns, and the
 * test task runs that copy. A link — rather than a copy — would not do: `simctl spawn` resolves
 * a symbolic link to the original location, and a hard link may not be possible across volumes.
 */
@DisableCachingByDefault(because = "Only copies files, which is faster than fetching them from a cache")
internal abstract class CopyTestPackageResourcesTask : DefaultTask() {
    /** The test executable, as the link task produced it. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val executable: RegularFileProperty

    /**
     * The dSYM of [executable], which Kotlin/Native reads the file and line of a stack trace
     * from. Missing for a binary built without debug information.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val debugSymbols: ConfigurableFileCollection

    /**
     * The products directories of the packages the executable links, built by the Swift Build
     * engine. Only their resource bundles are copied, see [resourceBundles].
     */
    @get:Internal
    abstract val productsDirectories: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /**
     * The content of the bundles to copy, tracked without the rest of [productsDirectories]: the
     * objects, modules and frameworks there are the compile task's business.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:IgnoreEmptyDirectories
    val resourceBundles: FileTree
        get() = productsDirectories.asFileTree.matching { it.include(RESOURCE_BUNDLE_PATTERNS) }

    /** Where the copy of [executable] is, the one for the test task to run. */
    @get:Internal
    val copiedExecutable: Provider<RegularFile>
        get() = outputDirectory.file(executable.map { it.asFile.name })

    init {
        description = "Copy a test executable next to the resources of the Swift packages it links"
        group = "io.github.frankois944.spmForKmp.tasks"
        onlyIf {
            HostManager.hostIsMac
        }
        // Without test sources, the link task has nothing to link; the test task then skips
        // itself too, for the same reason.
        onlyIf {
            executable.get().asFile.exists()
        }
    }

    @TaskAction
    fun copy() {
        val destination = outputDirectory.get().asFile
        // what an earlier run copied may be gone from the packages since
        destination.deleteRecursively()
        destination.mkdirs()

        val executableFile = executable.get().asFile
        logger.debug("Copy the test executable {} to {}", executableFile, destination)
        Files.copy(
            executableFile.toPath(),
            destination.resolve(executableFile.name).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.COPY_ATTRIBUTES,
        )
        debugSymbols.files
            .filter { it.exists() }
            .forEach { dSYM -> copyDirectory(dSYM, destination) }

        productsDirectories.files
            .flatMap(::findResourceBundles)
            // a dependency shared by two packages is built, with its bundle, in both
            .distinctBy { it.name }
            .forEach { bundle -> copyDirectory(bundle, destination) }
    }

    private fun copyDirectory(
        source: File,
        destinationDir: File,
    ) {
        logger.debug("Copy {} to {}", source, destinationDir)
        source.toPath().copyToRecursively(
            target = destinationDir.resolve(source.name).toPath(),
            overwrite = true,
            followLinks = true,
            onError = { from, to, error ->
                logger.error("SKIP_SUBTREE: Can't copy {} to {}", from, to, error)
                OnErrorResult.SKIP_SUBTREE
            },
        )
    }
}
