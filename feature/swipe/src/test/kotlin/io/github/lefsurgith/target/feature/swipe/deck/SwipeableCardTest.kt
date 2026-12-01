package io.github.lefsurgith.target.feature.swipe.deck

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Nothing is decided by accident, every gesture has a button twin. */
@RunWith(AndroidJUnit4::class)
class SwipeableCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    /** Like the deck: after a decision the next company (a new key) takes the place of the card that flew off. */
    private fun setCard() = compose.setContent {
        var current by remember { mutableIntStateOf(0) }
        Box(Modifier.size(400.dp, 600.dp)) {
            SwipeableCard(
                key = current,
                onKeep = {
                    events += "keep"
                    current++
                },
                onReject = {
                    events += "reject"
                    current++
                },
                onDetails = { events += "details" },
            ) {
                Text("EXEMPLE LOGICIEL $current")
            }
        }
    }

    @Test
    fun swipeRightKeepsAndSwipeLeftRejects() {
        setCard()
        compose.onNodeWithTag(SWIPE_CARD_TAG).performTouchInput { swipeRight(startX = left + 10f, endX = right) }
        compose.waitForIdle()
        compose.onNodeWithTag(SWIPE_CARD_TAG).performTouchInput { swipeLeft(startX = right - 10f, endX = left) }
        compose.waitForIdle()
        assertThat(events).containsExactly("keep", "reject").inOrder()
    }

    @Test
    fun shortDragDecidesNothing() {
        setCard()
        compose.onNodeWithTag(SWIPE_CARD_TAG).performTouchInput { swipeRight(startX = centerX, endX = centerX + 40f) }
        compose.waitForIdle()
        assertThat(events).isEmpty()
    }

    @Test
    fun accessibilityActionsMirrorTheGestures() {
        setCard()
        val actions = compose.onNodeWithTag(SWIPE_CARD_TAG).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertThat(actions.map { it.label }).containsExactly("Retenir", "Écarter", "Détails")
        actions.first { it.label == "Retenir" }.action()
        assertThat(events).containsExactly("keep")
    }

    @Test
    fun decisionThresholds() {
        assertThat(swipeDecision(200f, 0f, 100f)).isEqualTo(SwipeDecision.KEEP)
        assertThat(swipeDecision(-200f, 0f, 100f)).isEqualTo(SwipeDecision.REJECT)
        assertThat(swipeDecision(20f, -200f, 100f)).isEqualTo(SwipeDecision.DETAILS)
        assertThat(swipeDecision(90f, -90f, 100f)).isNull()
    }
}
