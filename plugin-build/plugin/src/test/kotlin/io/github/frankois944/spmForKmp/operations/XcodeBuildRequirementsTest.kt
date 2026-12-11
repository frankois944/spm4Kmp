package io.github.frankois944.spmForKmp.operations

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XcodeBuildRequirementsTest {
    private val xcode27 = "Xcode 27.2\nBuild version 27B52\n"
    private val xcode26 = "Xcode 26.0.1\nBuild version 17A400\n"

    @Test
    fun `the xcode version is read from xcodebuild -version`() {
        assertEquals("27.2", parseXcodeVersion(xcode27))
        assertEquals("26.0.1", parseXcodeVersion(xcode26))
        assertEquals("27", parseXcodeVersion("Xcode 27\nBuild version 27A266a"))
        assertNull(parseXcodeVersion("xcode-select: error: tool 'xcodebuild' requires Xcode"))
    }

    @Test
    fun `kotlin 2_4 and xcode 27 or later are accepted`() {
        assertNull(xcodebuildRequirementsError("2.4.0", xcode27))
        assertNull(xcodebuildRequirementsError("2.4.20", xcode27))
        assertNull(xcodebuildRequirementsError("2.5.0", "Xcode 28.0\nBuild version 28A1"))
    }

    @Test
    fun `an older kotlin is refused`() {
        val error = assertNotNull(xcodebuildRequirementsError("2.2.20", xcode27))
        assertTrue("found Kotlin 2.2.20." in error, error)
    }

    @Test
    fun `an older xcode is refused`() {
        val error = assertNotNull(xcodebuildRequirementsError("2.4.20", xcode26))
        assertTrue("found Xcode 26.0.1." in error, error)
    }

    @Test
    fun `both are reported when both are too old`() {
        val error = assertNotNull(xcodebuildRequirementsError("2.2.20", xcode26))
        assertTrue("found Kotlin 2.2.20 and Xcode 26.0.1." in error, error)
        assertTrue("`native` or `swiftbuild`" in error, error)
    }

    @Test
    fun `an xcode whose version cannot be read is refused`() {
        val error = assertNotNull(xcodebuildRequirementsError("2.4.20", ""))
        assertTrue("Xcode of an unknown version" in error, error)
    }
}
