package com.tvtools.app.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tvtools.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemoteDirectionTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun circularRemoteKeepsPhysicalDirectionInRtl() = assertDirections { DPadPad(it) }

    @Test
    fun classicRemoteKeepsPhysicalDirectionInRtl() = assertDirections { ClassicPad(it) }

    @Test
    fun minimalRemoteKeepsPhysicalDirectionInRtl() = assertDirections { MinimalPad(it) }

    @Test
    fun mediaRemoteKeepsPhysicalDirectionInRtl() = assertDirections { MediaFirstPad(it, null) }

    private fun assertDirections(content: @Composable ((Int) -> Unit) -> Unit) {
        val sent = mutableListOf<Int>()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                content { sent.add(it) }
            }
        }
        val left = composeRule.onNodeWithContentDescription(context.getString(R.string.left))
        val right = composeRule.onNodeWithContentDescription(context.getString(R.string.right))
        assertTrue(left.fetchSemanticsNode().boundsInRoot.right < right.fetchSemanticsNode().boundsInRoot.left)
        left.performClick()
        right.performClick()
        composeRule.runOnIdle { assertEquals(listOf(KEY_DPAD_LEFT, KEY_DPAD_RIGHT), sent) }
    }
}
