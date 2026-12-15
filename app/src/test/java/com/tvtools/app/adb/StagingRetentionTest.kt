package com.tvtools.app.adb

import org.junit.Assert.assertEquals
import org.junit.Test

class StagingRetentionTest {

    @Test
    fun `only unreferenced staging entries are swept`() {
        val listing = listOf(
            "tvtools_install_ab12cd34-0000-0000-0000-000000000000.apk",
            "tvtools_install_keepkeep-0000.apk",
            "tvtools_split_deadbeef",
            "tvtools_split_keepkeep",
            "tvtools-input.jar",
            "tvtools_data.tar",
            "../sdcard",
            "tvtools_install_",
            "tvtools_install_../../sdcard",
            "other-app.apk",
        ).joinToString("\n")

        val swept = stagingSweepNames(listing, keepIds = setOf("keepkeep"))

        assertEquals(
            listOf(
                "tvtools_install_ab12cd34-0000-0000-0000-000000000000.apk",
                "tvtools_split_deadbeef",
            ),
            swept,
        )
    }

    @Test
    fun `an empty listing sweeps nothing`() {
        assertEquals(emptyList<String>(), stagingSweepNames("", emptySet()))
        assertEquals(emptyList<String>(), stagingSweepNames("\r\n", emptySet()))
    }
}
