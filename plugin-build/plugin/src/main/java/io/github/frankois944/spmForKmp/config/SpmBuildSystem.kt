package io.github.frankois944.spmForKmp.config

/**
 * The build engine the package is compiled with.
 *
 * They lay their output out differently, so the plugin reads whichever one built the package
 * through a layout of its own; see the `SpmBuildLayout` in `tasks.utils`.
 */
public enum class SpmBuildSystem {
    /**
     * `swift build --build-system native`, the build system SwiftPM used up to Swift 6.3, and still
     * supports.
     *
     * Deprecated upstream since Swift 6.4 and slated for removal, but it is what the plugin has
     * always built with, and it remains the default until the `swiftbuild` path has been proven
     * against the whole test suite.
     */
    NATIVE,

    /**
     * `swift build --build-system swiftbuild`, the Swift Build engine, which SwiftPM defaults to
     * from Swift 6.4 (Xcode 27).
     *
     * Requires a toolchain that understands `--build-system`; on older ones the plugin falls
     * back to [NATIVE].
     */
    SWIFTBUILD,

    /**
     * `xcodebuild build` on the scheme of the package, which is how Xcode itself builds it.
     *
     * Runs the same Swift Build engine as [SWIFTBUILD], driven by Xcode rather than by SwiftPM, so
     * the products are the same and laid out the same way. Xcode does not link a static library
     * product, though: the plugin archives the objects it builds into `lib<Product>.a` itself.
     *
     * The dependencies are still resolved by `swift package resolve`, and xcodebuild reads that
     * resolution where it is. `swiftBinPath`, `sharedConfigPath` and `sharedSecurityPath` have no
     * xcodebuild counterpart and only apply to the resolution.
     *
     * Needs Kotlin 2.4.0 or later: the build stops with an error on an older one.
     */
    XCODEBUILD,
    ;

    /**
     * The value to pass to `swift build --build-system`, `null` for [XCODEBUILD], which does not
     * build through `swift build`.
     */
    internal fun flagValue(): String? =
        when (this) {
            NATIVE, SWIFTBUILD -> name.lowercase()
            XCODEBUILD -> null
        }

    /** Whether the package is built by the Swift Build engine, [SWIFTBUILD] or [XCODEBUILD]. */
    internal fun usesSwiftBuildEngine(): Boolean =
        when (this) {
            NATIVE -> false
            SWIFTBUILD, XCODEBUILD -> true
        }
}
