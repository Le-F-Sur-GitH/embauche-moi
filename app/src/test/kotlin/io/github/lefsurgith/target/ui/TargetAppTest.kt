package io.github.lefsurgith.target.ui

import android.app.Application
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
import io.github.lefsurgith.target.feature.letters.R as LettersR
import io.github.lefsurgith.target.feature.search.R as SearchR
import io.github.lefsurgith.target.feature.settings.R as SettingsR
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class TargetAppTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private fun str(id: Int) = context.getString(id)

    /** The top bar repeats the tab label, so target the selectable bottom bar item explicitly. */
    private fun navItem(labelRes: Int): SemanticsNodeInteraction =
        compose.onNode(hasText(str(labelRes)) and isSelectable())

    @Before
    fun setUp() {
        compose.setContent {
            TargetTheme(dynamicColor = false) { TargetApp() }
        }
    }

    @Test
    fun startsOnSearch() {
        compose.onNodeWithText(str(SearchR.string.feature_search_empty_title)).assertIsDisplayed()
        navItem(R.string.nav_search).assertIsSelected()
    }

    @Test
    fun bottomBarNavigatesToLetters() {
        navItem(R.string.nav_letters).performClick()

        compose.onNodeWithText(str(LettersR.string.feature_letters_empty_title)).assertIsDisplayed()
        navItem(R.string.nav_letters).assertIsSelected()
    }

    @Test
    fun settingsActionOpensSettingsWithBackButton() {
        compose.onNodeWithContentDescription(str(R.string.action_open_settings)).performClick()

        compose.onNodeWithText(str(SettingsR.string.feature_settings_empty_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(str(R.string.action_back)).performClick()
        compose.onNodeWithText(str(SearchR.string.feature_search_empty_title)).assertIsDisplayed()
    }
}
