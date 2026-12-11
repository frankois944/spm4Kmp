package io.github.frankois944.spmForKmp

import com.autonomousapps.kit.GradleBuilder
import com.autonomousapps.kit.truth.TestKitTruth.Companion.assertThat
import io.github.frankois944.spmForKmp.config.AppleCompileTarget
import io.github.frankois944.spmForKmp.fixture.KotlinSource
import io.github.frankois944.spmForKmp.fixture.SmpKMPTestFixture
import io.github.frankois944.spmForKmp.fixture.SwiftSource
import io.github.frankois944.spmForKmp.utils.BaseTest
import io.github.frankois944.spmForKmp.utils.TestBuildSystem
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A Kotlin test reading, through `Bundle.module`, the resources of a dependency and of the bridge.
 *
 * Under `native`, the accessor SwiftPM generates falls back to the bundle's path in the build
 * directory. The Swift Build engine's has no such fallback, so under `swiftbuild` and
 * `xcodebuild` the test only finds the bundles if the plugin put them next to the executable it
 * runs. Run it there with `-Pspmforkmp.testBuildSystem=xcodebuild`.
 */
class TestResourcesTest : BaseTest() {
    @Test
    fun `kotlin tests read the package resources`() {
        val localPackageDirectory = File("src/functionalTest/resources/LocalSourceDummyFramework")
        // a simulator test and a host test, which Kotlin runs through tasks of different types
        val targets = listOf(AppleCompileTarget.iosSimulatorArm64, AppleCompileTarget.macosArm64)
        val fixture =
            SmpKMPTestFixture
                .builder()
                .withBuildPath(testProjectDir.root.absolutePath)
                .withTargets(*targets.toTypedArray())
                .withRawDependencies(
                    KotlinSource.of(
                        content =
                            """
                            localPackage(
                                path = "${localPackageDirectory.absolutePath}",
                                packageName = "LocalSourceDummyFramework",
                                products = {
                                    add("LocalSourceDummyFramework")
                                },
                            )
                            """.trimIndent(),
                    ),
                ).withSwiftSources(
                    SwiftSource.of(
                        content =
                            """
                            import Foundation
                            import LocalSourceDummyFramework

                            @objcMembers public class PackageResources: NSObject {
                                public static func fromDependency() -> String {
                                    LocalSourceDummy().getMyInternalResource()
                                }

                                public static func fromBridge() -> String? {
                                    guard let url = Bundle.module.url(forResource: "bridgeResource", withExtension: "txt") else {
                                        return nil
                                    }
                                    return try? String(contentsOf: url, encoding: .utf8)
                                }
                            }
                            """.trimIndent(),
                    ),
                    SwiftSource.of(
                        filename = "Resources-process/bridgeResource.txt",
                        content = "bridge content",
                    ),
                ).withKotlinSources(
                    KotlinSource.of(
                        className = "PackageResourcesTest",
                        sourceSet = "appleTest",
                        imports =
                            listOf(
                                "dummy.PackageResources",
                                "kotlin.test.Test",
                                "kotlin.test.assertEquals",
                            ),
                        content =
                            """
                            @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                            class PackageResourcesTest {
                                @Test
                                fun readDependencyResource() {
                                    assertEquals("please read my content\n", PackageResources.fromDependency())
                                }

                                @Test
                                fun readBridgeResource() {
                                    assertEquals("bridge content", PackageResources.fromBridge())
                                }
                            }
                            """.trimIndent(),
                    ),
                ).build()
        val testTasks = targets.map { target -> ":library:${target}Test" }
        val copyTasks =
            targets.map { target -> ":library:SwiftPackageConfigAppleCopyPackageResourcesToDebugTest${target.capitalized()}" }

        // When
        val result =
            GradleBuilder
                .runner(fixture.gradleProject.rootDir, *testTasks.toTypedArray())
                .build()

        // Then
        testTasks.forEach { task -> assertThat(result).task(task).succeeded() }
        val libraryDir = fixture.gradleProject.rootDir.resolve("library")
        targets.forEach { target ->
            val reports = libraryDir.resolve("build/test-results/${target}Test")
            assertTrue(
                reports.walk().any { it.name.endsWith(".xml") && it.readText().contains("PackageResourcesTest") },
                "No test of PackageResourcesTest ran for $target, in $reports",
            )
        }
        if (TestBuildSystem.usesSwiftBuildEngine) {
            copyTasks.forEach { task -> assertThat(result).task(task).succeeded() }
            targets.forEach { target ->
                val copied = libraryDir.resolve("build/spmKmpPlugin/testBinaries/$target/debugTest")
                listOf(
                    "test.kexe",
                    "dummy_dummy.bundle",
                    "LocalSourceDummyFramework_LocalSourceDummyFramework.bundle",
                ).forEach { name ->
                    assertTrue(copied.resolve(name).exists(), "$name is missing from $copied")
                }
            }

            // Nothing writes into the link task's output directory, so the test executable is
            // not linked again.
            val rerun =
                GradleBuilder
                    .runner(fixture.gradleProject.rootDir, *testTasks.toTypedArray())
                    .build()
            targets.forEach { target ->
                assertEquals(
                    TaskOutcome.UP_TO_DATE,
                    rerun.task(":library:linkDebugTest${target.capitalized()}")?.outcome,
                )
            }
            copyTasks.forEach { task -> assertEquals(TaskOutcome.UP_TO_DATE, rerun.task(task)?.outcome) }
        } else {
            copyTasks.forEach { task -> assertNull(result.task(task), "$task should not run under native") }
        }
    }

    private fun AppleCompileTarget.capitalized(): String = name.replaceFirstChar { it.uppercase() }
}
