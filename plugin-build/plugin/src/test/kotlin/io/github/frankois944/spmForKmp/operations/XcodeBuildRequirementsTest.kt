package io.github.frankois944.spmForKmp.operations

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XcodeBuildRequirementsTest {
    @Test
    fun `kotlin 2_4 or later is accepted`() {
        assertNull(xcodebuildRequirementsError("2.4.0"))
        assertNull(xcodebuildRequirementsError("2.4.20"))
        assertNull(xcodebuildRequirementsError("2.5.0"))
    }

    @Test
    fun `an older kotlin is refused with what to do about it`() {
        val error = assertNotNull(xcodebuildRequirementsError("2.2.20"))
        assertTrue("needs Kotlin 2.4.0 or later, found Kotlin 2.2.20." in error, error)
        assertTrue("`native` or `swiftbuild`" in error, error)
    }

    @Test
    fun `the last release before 2_4 is refused`() {
        assertNotNull(xcodebuildRequirementsError("2.3.21"))
    }
}
