package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageNameIngestTest {

    @Test
    fun `ordinary listings survive`() {
        assertEquals(
            listOf("com.good" to ""),
            parseUserAppListing("package:com.good"),
        )
        assertEquals(
            listOf("com.good" to "/data/app/~~x==/com.good/base.apk"),
            parseUserAppListing("package:/data/app/~~x==/com.good/base.apk=com.good"),
        )
    }

    @Test
    fun `a package name carrying shell syntax is dropped`() {
        val hostile = listOf(
            "package:com.x; reboot",
            "package:com.x && id",
            "package:com.x\u0060id\u0060",
            "package:com.x\$(id)",
            "package:com.x|sh",
            "package:com..x",
            "package:../outside",
            "package:/data/app/x.apk=com.x;reboot",
        )
        hostile.forEach { line ->
            assertTrue(line, parseUserAppListing(line).isEmpty())
        }
    }

    @Test
    fun `one bad line does not hide the good ones`() {
        val output = """
            package:com.good
            package:com.x; reboot
            package:com.also.good
        """.trimIndent()

        assertEquals(listOf("com.also.good", "com.good"), parseUserAppListing(output).map { it.first }.sorted())
    }
}
