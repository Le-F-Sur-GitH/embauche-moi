package io.github.lefsurgith.target.ui

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.composable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
import io.github.lefsurgith.target.feature.letters.R as LettersR
import io.github.lefsurgith.target.feature.letters.navigation.lettersScreen
import io.github.lefsurgith.target.feature.outbox.navigation.outboxScreen
import io.github.lefsurgith.target.feature.profile.navigation.ProfileRoute
import io.github.lefsurgith.target.feature.search.R as SearchR
import io.github.lefsurgith.target.feature.search.navigation.searchScreen
import io.github.lefsurgith.target.feature.settings.navigation.SettingsRoute
import io.github.lefsurgith.target.feature.swipe.navigation.swipeScreen
import io.github.lefsurgith.target.feature.tracking.navigation.trackingScreen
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
            TargetTheme(dynamicColor = false) {
                // Profile and settings need Hilt and the encrypted database: stubbed to test the shell.
                TargetApp(navGraph = {
                    searchScreen()
                    swipeScreen()
                    lettersScreen()
                    outboxScreen()
                    trackingScreen()
                    composable<ProfileRoute> { Text(PROFILE_STUB) }
                    composable<SettingsRoute> { Text(SETTINGS_STUB) }
                })
            }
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

        compose.onNodeWithText(SETTINGS_STUB).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.title_settings)).assertIsDisplayed()
        compose.onNodeWithContentDescription(str(R.string.action_back)).performClick()
        compose.onNodeWithText(str(SearchR.string.feature_search_empty_title)).assertIsDisplayed()
    }

    @Test
    fun profileActionOpensProfile() {
        compose.onNodeWithContentDescription(str(R.string.action_open_profile)).performClick()
        compose.onNodeWithText(PROFILE_STUB).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.title_profile)).assertIsDisplayed()
    }

    private companion object {
        const val PROFILE_STUB = "profile-destination"
        const val SETTINGS_STUB = "settings-destination"
    }
}
