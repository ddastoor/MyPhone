package com.myphone.dialer.ui.audit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Proves [UiLayoutAuditor] catches each kind of defect, and stays quiet on correct layouts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class UiLayoutAuditorSelfTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun kinds() = UiLayoutAuditor.audit(composeRule).map { it.kind }.toSet()

    @Test
    fun `text cut off without an ellipsis is reported`() {
        composeRule.setContent {
            Box(Modifier.size(60.dp, 18.dp)) {
                Text("A long sentence that can never fit in such a tiny box")
            }
        }
        assertTrue(UiLayoutAuditor.Kind.TEXT_CUT in kinds())
    }

    @Test
    fun `text ending in an ellipsis is fine`() {
        composeRule.setContent {
            Box(Modifier.width(60.dp)) {
                Text("A long sentence that can never fit", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        assertTrue(UiLayoutAuditor.Kind.TEXT_CUT !in kinds())
    }

    @Test
    fun `button hidden by a clipping parent is reported`() {
        composeRule.setContent {
            Box(Modifier.size(100.dp).clipToBounds()) {
                Button(onClick = {}, modifier = Modifier.offset(x = 60.dp)) { Text("Save") }
            }
        }
        assertTrue(UiLayoutAuditor.Kind.CLIPPED in kinds())
    }

    @Test
    fun `content below the screen without scrolling is reported, with scrolling it is fine`() {
        composeRule.setContent {
            Column {
                repeat(30) { Text("Row number $it with some text", modifier = Modifier.size(300.dp, 40.dp)) }
            }
        }
        val found = kinds()
        assertTrue("$found", UiLayoutAuditor.Kind.CLIPPED in found || UiLayoutAuditor.Kind.UNREACHABLE in found)
    }

    @Test
    fun `scrollable column with the same content is fine`() {
        composeRule.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                repeat(30) { Text("Row number $it with some text", modifier = Modifier.size(300.dp, 40.dp)) }
            }
        }
        val found = kinds()
        assertTrue("$found", UiLayoutAuditor.Kind.UNREACHABLE !in found && UiLayoutAuditor.Kind.CLIPPED !in found)
    }
}
