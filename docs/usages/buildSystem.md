# Build Systems

The plugin compiles your bridge and its dependencies with one of three build systems. They all
take the same configuration and produce the same cinterop definitions; what changes is the tool
doing the build.

| Build system | Command | Engine | Since |
| --- | --- | --- | --- |
| `NATIVE` | `swift build --build-system native` | SwiftPM's original build system, deprecated upstream since Swift 6.4 | always — **the default** |
| `SWIFTBUILD` | `swift build --build-system swiftbuild` | Swift Build, SwiftPM's default since Swift 6.4 (Xcode 27) | 1.10.0 |
| `XCODEBUILD` | `xcodebuild build` | Swift Build, driven by Xcode the way it builds a package for an app | 1.11.0, with Kotlin 2.4.0 and Xcode 27 or later |

Whichever you pick, the dependencies are resolved the same way, with `swift package resolve`.

## Choosing a build system

Set it for a package with [`buildSystem`](../references/swiftPackageConfig.md#buildsystem):

```kotlin title="build.gradle.kts"
import io.github.frankois944.spmForKmp.config.SpmBuildSystem

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { target ->
        target.swiftPackageConfig(cinteropName = "nativeIosShared") {
            buildSystem = SpmBuildSystem.XCODEBUILD
        }
    }
}
```

Or for the whole build, in `gradle.properties`:

```properties title="gradle.properties"
spmforkmp.buildSystem=xcodebuild
```

The value is one of `native`, `swiftbuild` or `xcodebuild`, case-insensitive. The DSL wins over the
property, and when neither is set the plugin builds with `native`.

!!! tip "Try a build system without editing your build"

    The property can also be passed on the command line, which is the quickest way to check that a
    project builds the same with another build system:

    ```bash
    ./gradlew build -Pspmforkmp.buildSystem=xcodebuild
    ```

Switching needs no `clean`: each build system builds into directories of its own, see
[where things are built](#where-things-are-built).

## `swiftbuild`

`swift build --build-system swiftbuild` builds with Swift Build, the engine SwiftPM moved to in
Swift 6.4 and the one Xcode uses.

It needs a toolchain that offers it. The `--build-system` flag arrived in Swift 6.0, which listed
`native` and `xcode`, and `swiftbuild` only appears in later releases. The plugin reads what the
toolchain offers from `swift build --help`; when `swiftbuild` is not there, it builds with `native`
and warns.

## `xcodebuild`

`xcodebuild` builds the package the way Xcode does when an app depends on it. It runs the same
engine as `swiftbuild`, so the modules, headers and resource bundles it produces are the same. Use
it to build your bridge with exactly the toolchain and settings of your Xcode installation.

!!! warning "Kotlin 2.4.0 and Xcode 27 or later"

    `xcodebuild` needs both. With an older Kotlin or Xcode, the build stops with an error naming
    the version to upgrade, rather than building something cinterop cannot import: with Kotlin
    2.2 and Xcode 26, cinterop fails on module redefinitions. `native` and `swiftbuild` keep
    working with Kotlin 2.2.20 and later.

The plugin builds the scheme of the generated package, named after the cinterop, once per target:

- **Destination.** A generic one (`generic/platform=iOS Simulator`, `generic/platform=watchOS`…),
  so no simulator or device has to exist, narrowed down to the target's architecture with `ARCHS`.
- **Deployment target.** Passed as the platform's setting, `IPHONEOS_DEPLOYMENT_TARGET`,
  `MACOSX_DEPLOYMENT_TARGET`, `TVOS_DEPLOYMENT_TARGET` or `WATCHOS_DEPLOYMENT_TARGET`, from
  [`minIos`, `minMacos`, `minTvos` and `minWatchos`](../references/swiftPackageConfig.md#deployment-targets).
- **Dependencies.** Read from what `swift package resolve` resolved, through
  `-clonedSourcePackagesDirPath`. xcodebuild does not fetch or resolve anything itself
  (`-disableAutomaticPackageResolution -onlyUsePackageVersionsFromResolvedFile`).
- **Static library.** Xcode builds an object file per target but does not link a static library
  product. The plugin archives those objects into `lib<cinteropName>.a` itself, as
  `swift build` would have.
- **No index store, debug information or code signing.** The plugin signs the frameworks it embeds
  in your app itself.

The configuration maps onto xcodebuild as follows:

| Configuration | `xcodebuild` |
| --- | --- |
| [`debug`](../references/swiftPackageConfig.md#debug) | `-configuration Debug` or `Release` |
| [`toolchain`](../references/swiftPackageConfig.md#toolchain) | `-toolchain` |
| [`sharedCachePath`](../references/swiftPackageConfig.md#sharedcachepath) | `-packageCachePath` |
| [`swiftBinPath`](../references/swiftPackageConfig.md#swiftbinpath) | not used to build, only to resolve |
| [`sharedConfigPath`](../references/swiftPackageConfig.md#sharedconfigpath), [`sharedSecurityPath`](../references/swiftPackageConfig.md#sharedsecuritypath) | not used to build, only to resolve |

xcodebuild builds with the Xcode selected by `xcode-select`, or by `DEVELOPER_DIR` when it is set.

!!! note "Building from an Xcode build phase"

    xcodebuild reads every environment variable as a build setting. When Gradle runs from a build
    phase of your app, the environment carries the app's own settings, such as
    `CONFIGURATION_BUILD_DIR`. The plugin only passes the variables the tools need to run (`PATH`,
    `HOME`, `DEVELOPER_DIR`, `TOOLCHAINS`, locale and proxy variables), so the package is never
    built into your app's directories.

## Requirements of the Swift Build engine

`swiftbuild` and `xcodebuild` are stricter than `native` in three ways.

**Deployment targets.** They fail the build when a deployment target is below what the installed
SDK supports, where `native` built it anyway. The plugin reads that floor from the SDK and warns
while you are still on `native`, so a deployment target to raise shows up before you switch.

**`watchosArm32`.** The watchOS SDK of Xcode 27 can no longer build for `armv7k`, whatever the
deployment target. Build `watchosArm32` with an older Xcode, or drop it.

**Package resources in Kotlin tests.** A package with resources reaches them through
`Bundle.module`, an accessor SwiftPM generates. Under `native`, it falls back to the absolute path
of the bundle in the build directory. The Swift Build engine generates another one, the same for
`swiftbuild` and `xcodebuild`, with no such fallback: it only looks in the resources of the running
app, in those of the framework holding the code, and next to the executable.

An app is fine when its Xcode build phase runs the plugin (`embedAndSignAppleFrameworkForXcode`):
the plugin copies the bundles into it (see
[Bundle Resources](../bridge.md#bundle-resources-since-v190)). A Kotlin/Native test executable
(`iosSimulatorArm64Test` and the like) gets no copy, so a test that reads a resource, of a
dependency or of your own bridge, stops with `unable to find bundle named <Package>_<Target>`.
Keep those tests on `native`.

## Where things are built

Everything stays in the package's scratch directory, under
[`spmWorkingPath`](../references/swiftPackageConfig.md#spmworkingpath). Neither Swift Build
driver puts the architecture in its output paths, so they build each target in a directory of its
own and share a single resolution:

| Build system | Resolution | Products of a target |
| --- | --- | --- |
| `native` | `scratch/` | `scratch/<triple>/<debug\|release>/` |
| `swiftbuild` | `scratch/shared/` | `scratch/<target>/out/Products/<Config>[-<sdk>]/` |
| `xcodebuild` | `scratch/shared/` | `scratch/<target>/Build/Products/<Config>[-<sdk>]/` |

For example, `iosSimulatorArm64` in release lands in `scratch/iosSimulatorArm64/Build/Products/Release-iphonesimulator/`
with `xcodebuild`. The SDK suffix is left out for macOS (`Products/Release`).

Building targets in separate directories also lets Gradle build them in parallel.
