package io.github.frankois944.spmForKmp.tasks.apple.copyTestPackageResources

import io.github.frankois944.spmForKmp.PLUGIN_NAME
import io.github.frankois944.spmForKmp.TASK_COPY_TEST_PACKAGE_RESOURCES
import io.github.frankois944.spmForKmp.config.AppleCompileTarget
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.TaskProvider
import org.gradle.internal.extensions.stdlib.capitalized
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.ExecutionTaskHolder
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTargetWithTests
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.gradle.targets.native.KotlinNativeBinaryTestRun
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest
import org.jetbrains.kotlin.konan.target.HostManager
import java.io.File

/**
 * Makes the test tasks of each target in [productsByTarget] run a copy of their executable that
 * sits next to the resource bundles of the target's packages, see [CopyTestPackageResourcesTask].
 *
 * [productsByTarget] holds, for each target, the products directories of the packages the Swift
 * Build engine builds for it, carrying their compile tasks. `native` needs none of this: the
 * accessor it generates falls back to the bundle's absolute path in the build directory.
 *
 * Called once every package is configured, as a test executable links the packages of its target
 * together: one copy per test binary, holding the bundles of them all, whichever test runs use it.
 */
internal fun Project.configureTestExecutableResources(productsByTarget: Map<AppleCompileTarget, FileCollection>) {
    if (!HostManager.hostIsMac) return
    val kotlinTargets = extensions.getByType(KotlinMultiplatformExtension::class.java).targets
    productsByTarget.forEach { (cinteropTarget, productsDirectories) ->
        val ktTarget =
            kotlinTargets.findByName(cinteropTarget.name) as? KotlinNativeTargetWithTests<*>
                ?: return@forEach
        val copyTasks = mutableMapOf<String, TaskProvider<CopyTestPackageResourcesTask>>()
        ktTarget.testRuns.forEach { testRun ->
            val binary = testRun.testExecutableOrNull() ?: return@forEach
            val testTask = (testRun as? ExecutionTaskHolder<*>)?.executionTask ?: return@forEach
            val copyTask =
                copyTasks.getOrPut(binary.name) {
                    tasks.register(
                        getTestPackageResourcesTaskName(binary.name, cinteropTarget),
                        CopyTestPackageResourcesTask::class.java,
                    ) {
                        it.configureTask(
                            binary = binary,
                            cinteropTarget = cinteropTarget,
                            productsDirectories = productsDirectories,
                        )
                    }
                }
            testTask.configure { task ->
                (task as? KotlinNativeTest)?.executable(
                    copyTask.flatMap { it.copiedExecutable }.map { it.asFile },
                )
            }
        }
    }
}

internal fun getTestPackageResourcesTaskName(
    binaryName: String,
    cinteropTarget: AppleCompileTarget,
): String =
    "${PLUGIN_NAME.capitalized()}Apple${TASK_COPY_TEST_PACKAGE_RESOURCES.capitalized()}" +
        "${binaryName.capitalized()}${cinteropTarget.name.capitalized()}"

private fun CopyTestPackageResourcesTask.configureTask(
    binary: TestExecutable,
    cinteropTarget: AppleCompileTarget,
    productsDirectories: FileCollection,
) {
    // mapped from the task provider, so it carries the dependency on the link task
    val linkedExecutable = binary.linkTaskProvider.map { it.outputFile.get() }
    executable.fileProvider(linkedExecutable)
    debugSymbols.from(linkedExecutable.map { File("${it.path}.dSYM") })
    this.productsDirectories.from(productsDirectories)
    outputDirectory.set(
        project.layout.buildDirectory
            .dir("spmKmpPlugin/testBinaries/${cinteropTarget.name}/${binary.name}"),
    )
}

/**
 * The binary [this] test run executes, or `null` for a run not given one yet: Kotlin only sets it
 * for the runs it creates itself, a run created in a build script waits for
 * `setExecutionSourceFrom`.
 */
private fun KotlinNativeBinaryTestRun.testExecutableOrNull(): TestExecutable? =
    try {
        executionSource.binary
    } catch (ignored: UninitializedPropertyAccessException) {
        null
    }
