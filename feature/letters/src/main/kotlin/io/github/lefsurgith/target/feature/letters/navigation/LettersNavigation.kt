package io.github.lefsurgith.target.feature.letters.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import io.github.lefsurgith.target.feature.letters.LettersEntry
import kotlinx.serialization.Serializable

/** Letters tab (spec 5): selected companies and their letters. */
@Serializable
data object LettersRoute

fun NavController.navigateToLetters(navOptions: NavOptions? = null) = navigate(LettersRoute, navOptions)

fun NavGraphBuilder.lettersScreen() {
    composable<LettersRoute> { LettersEntry() }
}
