package com.tvtools.app.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StagingRetentionTest {
    @Test
    fun `single retries and all members of a split set keep their exact listing entries`() {
        val prefix = "/data/local/tmp/"
        val single = "tvtools_install_271be57a.apk"
        val split = "tvtools_split_271be57a"
        val keep = listOf(
            "$prefix$single",
            "$prefix$split/0.apk",
            "$prefix$split/1.apk",
        ).mapNotNull(::installStagingEntry).toSet()
        assertEquals(setOf(single, split), keep)
        assertEquals(
            listOf("tvtools_install_ab12cd34.apk", "tvtools_split_deadbeef"),
            stagingSweepNames(listOf(single, split, "tvtools_install_271be57b.apk ", "tvtools_install_ab12cd34.apk", "tvtools_split_deadbeef").joinToString("\r\n"), keep),
        )
        assertEquals(listOf(split), stagingSweepNames(split, setOf(single)))
    }

    @Test
    fun `unrelated and malformed names are not deletion candidates`() {
        val matches = listOf(
            "tvtools_install_ab12cd34-0000-0000-0000-000000000000.apk",
            "tvtools_split_deadbeef",
        )
        val noise = listOf(
            "tvtools_install_1.apk",
            "tvtools_split_1.apk",
            "tvtools_install_deadbeef",
            "tvtools_split_deadbeef.apk",
            "tvtools_split_ghijklmn",
            "tvtools_install_ab12cd34-0000.apk",
            " tvtools_install_ab12cd34.apk",
            "tvtools_install_ab12cd34.apk ",
            "/data/local/tmp/tvtools_install_ab12cd34.apk",
            "tvtools-input.jar",
            "../sdcard",
        )
        assertEquals(matches, stagingSweepNames((matches + noise).joinToString("\n")))
        assertEquals(emptyList<String>(), stagingSweepNames("\r\n"))
    }

    @Test
    fun `only exact staged paths contribute a keep entry`() {
        assertNull(installStagingEntry("/somewhere/tvtools_install_271be57a.apk"))
        assertNull(installStagingEntry("/data/local/tmp/tvtools_split_271be57a/00.apk"))
        assertNull(installStagingEntry("/data/local/tmp/tvtools_split_271be57a/../0.apk"))
        assertNull(installStagingEntry("/data/local/tmp/tvtools_install_271be57a.apk "))
    }
}
