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
import io.github.lefsurgith.target.feature.letters.navigation.LettersRoute
import io.github.lefsurgith.target.feature.outbox.navigation.OutboxRoute
import io.github.lefsurgith.target.feature.profile.navigation.ProfileRoute
import io.github.lefsurgith.target.feature.search.navigation.HomeRoute
import io.github.lefsurgith.target.feature.settings.navigation.SettingsRoute
import io.github.lefsurgith.target.feature.swipe.navigation.SwipeRoute
import io.github.lefsurgith.target.feature.tracking.navigation.TrackingRoute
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

    private lateinit var nav: androidx.navigation.NavHostController

    @Before
    fun setUp() {
        compose.setContent {
            TargetTheme(dynamicColor = false) {
                // Profile and settings need Hilt and the encrypted database: stubbed to test the shell.
                nav = androidx.navigation.compose.rememberNavController()
                TargetApp(navController = nav, navGraph = {
                    composable<HomeRoute> { Text(SEARCH_STUB) }
                    composable<SwipeRoute> { Text("swipe-destination") }
                    composable<LettersRoute> { Text(LETTERS_STUB) }
                    composable<OutboxRoute> { Text("outbox-destination") }
                    composable<TrackingRoute> { Text("tracking-destination") }
                    composable<ProfileRoute> { Text(PROFILE_STUB) }
                    composable<SettingsRoute> { Text(SETTINGS_STUB) }
                })
            }
        }
    }

    @Test
    fun startsOnHome() {
        compose.onNodeWithText(SEARCH_STUB).assertIsDisplayed()
        navItem(R.string.nav_home).assertIsSelected()
    }

    @Test
    fun bottomBarNavigatesToApplications() {
        navItem(R.string.nav_applications).performClick()

        compose.onNodeWithText("outbox-destination").assertIsDisplayed()
        navItem(R.string.nav_applications).assertIsSelected()
    }

    @Test
    fun sectionHeaderGoesBackFromTrackingToOutbox() {
        navItem(R.string.nav_applications).performClick()
        compose.onNodeWithText(str(R.string.section_tracking)).performClick()
        compose.onNodeWithText("tracking-destination").assertIsDisplayed()

        compose.onNodeWithText(str(R.string.section_to_send)).performClick()

        compose.onNodeWithText("outbox-destination").assertIsDisplayed()
    }

    @Test
    fun settingsOpenWithTitleAndBackButton() {
        // Home draws its own header with the settings and profile buttons: opened here directly.
        compose.runOnUiThread { nav.navigate(SettingsRoute) }

        compose.onNodeWithText(SETTINGS_STUB).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.title_settings)).assertIsDisplayed()
        compose.onNodeWithContentDescription(str(R.string.action_back)).performClick()
        compose.onNodeWithText(SEARCH_STUB).assertIsDisplayed()
    }

    @Test
    fun profileOpensWithTitle() {
        compose.runOnUiThread { nav.navigate(ProfileRoute) }
        compose.onNodeWithText(PROFILE_STUB).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.title_profile)).assertIsDisplayed()
    }

    private companion object {
        const val SEARCH_STUB = "search-destination"
        const val LETTERS_STUB = "letters-destination"
        const val PROFILE_STUB = "profile-destination"
        const val SETTINGS_STUB = "settings-destination"
    }
}
