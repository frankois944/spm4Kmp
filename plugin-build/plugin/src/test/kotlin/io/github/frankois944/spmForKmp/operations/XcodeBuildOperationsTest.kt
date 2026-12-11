package io.github.frankois944.spmForKmp.operations

import io.github.frankois944.spmForKmp.config.AppleCompileTarget
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The arguments below were checked against `xcodebuild` from Xcode 27.2, building a package with
 * a remote, a local and a binary dependency for several targets at once.
 */
class XcodeBuildOperationsTest {
    private fun request(
        target: AppleCompileTarget = AppleCompileTarget.iosSimulatorArm64,
        osVersion: String? = "15.0",
        debug: Boolean = false,
        toolchain: String? = null,
        packageCachePath: String? = null,
    ) = XcodeBuildRequest(
        scheme = "mybridge",
        target = target,
        osVersion = osVersion,
        debug = debug,
        derivedDataPath = "/scratch/iosSimulatorArm64",
        clonedSourcePackagesDir = "/scratch/shared",
        toolchain = toolchain,
        packageCachePath = packageCachePath,
        jobs = 8,
    )

    /** The value following [option] in the arguments. */
    private fun List<String>.valueOf(option: String): String = this[indexOf(option) + 1]

    @Test
    fun `builds the scheme into the target's derived data from the shared resolution`() {
        val args = request().arguments()

        assertEquals(listOf("xcodebuild", "build"), args.take(2))
        assertEquals("mybridge", args.valueOf("-scheme"))
        assertEquals("/scratch/iosSimulatorArm64", args.valueOf("-derivedDataPath"))
        assertEquals("/scratch/shared", args.valueOf("-clonedSourcePackagesDirPath"))
        assertEquals("8", args.valueOf("-jobs"))
        // the resolve task owns the resolution: xcodebuild must neither fetch nor re-resolve
        assertTrue("-disableAutomaticPackageResolution" in args)
        assertTrue("-onlyUsePackageVersionsFromResolvedFile" in args)
    }

    @Test
    fun `narrows a generic destination down to the target's architecture`() {
        val simulator = request(AppleCompileTarget.iosX64).arguments()
        assertEquals("generic/platform=iOS Simulator", simulator.valueOf("-destination"))
        assertTrue("ARCHS=x86_64" in simulator)
        assertTrue("ONLY_ACTIVE_ARCH=NO" in simulator)

        val watch = request(AppleCompileTarget.watchosArm64, osVersion = "9.0").arguments()
        assertEquals("generic/platform=watchOS", watch.valueOf("-destination"))
        assertTrue("ARCHS=arm64_32" in watch)
    }

    @Test
    fun `sets the deployment target of the target's platform`() {
        assertTrue("IPHONEOS_DEPLOYMENT_TARGET=15.0" in request().arguments())
        assertTrue(
            "MACOSX_DEPLOYMENT_TARGET=13.0" in request(AppleCompileTarget.macosArm64, osVersion = "13.0").arguments(),
        )
        assertTrue(
            "TVOS_DEPLOYMENT_TARGET=16.0" in request(AppleCompileTarget.tvosSimulatorArm64, osVersion = "16.0").arguments(),
        )
        assertTrue(
            "WATCHOS_DEPLOYMENT_TARGET=9.0" in request(AppleCompileTarget.watchosX64, osVersion = "9.0").arguments(),
        )
    }

    @Test
    fun `leaves the deployment target to the manifest when none is set`() {
        val args = request(osVersion = null).arguments()
        assertFalse(args.any { it.contains("_DEPLOYMENT_TARGET=") })
    }

    @Test
    fun `maps the build mode to an Xcode configuration`() {
        assertEquals("Release", request().arguments().valueOf("-configuration"))
        assertEquals("Debug", request(debug = true).arguments().valueOf("-configuration"))
    }

    @Test
    fun `passes the toolchain and the package cache only when they are set`() {
        val defaults = request().arguments()
        assertFalse("-toolchain" in defaults)
        assertFalse("-packageCachePath" in defaults)

        val custom = request(toolchain = "swift-6.4", packageCachePath = "/cache").arguments()
        assertEquals("swift-6.4", custom.valueOf("-toolchain"))
        assertEquals("/cache", custom.valueOf("-packageCachePath"))
    }

    @Test
    fun `every target has a destination and a deployment setting`() {
        AppleCompileTarget.entries.forEach { target ->
            assertTrue(target.xcodeDestination().startsWith("generic/platform="), "$target")
            assertTrue(target.deploymentTargetSettingName().endsWith("_DEPLOYMENT_TARGET"), "$target")
        }
    }

    /**
     * xcodebuild reads every environment variable as a build setting, so the settings of the Xcode
     * project running Gradle would otherwise redirect the package's build into that project's
     * directories.
     */
    @Test
    fun `keeps the build settings of a calling Xcode build out of the environment`() {
        val environment =
            xcodebuildEnvironment(
                source =
                    mapOf(
                        "PATH" to "/usr/bin",
                        "HOME" to "/Users/me",
                        "DEVELOPER_DIR" to "/Applications/Xcode.app/Contents/Developer",
                        "LC_ALL" to "en_US.UTF-8",
                        "CONFIGURATION_BUILD_DIR" to "/app/build",
                        "SYMROOT" to "/app/build",
                        "ARCHS" to "arm64 x86_64",
                        "SDKROOT" to "/sdk",
                    ),
                toolchain = null,
            )

        assertEquals(
            mapOf(
                "PATH" to "/usr/bin",
                "HOME" to "/Users/me",
                "DEVELOPER_DIR" to "/Applications/Xcode.app/Contents/Developer",
                "LC_ALL" to "en_US.UTF-8",
            ),
            environment,
        )
    }

    @Test
    fun `selects the toolchain through the environment as well`() {
        val environment = xcodebuildEnvironment(mapOf("TOOLCHAINS" to "old"), toolchain = "swift-6.4")
        assertEquals("swift-6.4", environment["TOOLCHAINS"])
    }

    @Test
    fun `archives every object of the products directory, in a stable order`() {
        val products = Files.createTempDirectory("xcodebuild-products").toFile()
        listOf("mybridge.o", "CryptoSwift.o", "LocalSourceDummyFramework.o").forEach {
            products.resolve(it).writeText("")
        }
        products.resolve("mybridge.swiftmodule").mkdirs()
        products.resolve("mybridge_mybridge.bundle").mkdirs()
        products.resolve("libmybridge.a").writeText("")

        assertEquals(
            listOf("CryptoSwift.o", "LocalSourceDummyFramework.o", "mybridge.o"),
            staticLibraryObjects(products).map { it.name },
        )
    }

    @Test
    fun `a missing products directory has no object to archive`() {
        assertEquals(emptyList(), staticLibraryObjects(Files.createTempDirectory("empty").toFile().resolve("none")))
    }
}
