package io.github.lefsurgith.target.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.feature.letters.navigation.LettersRoute
import io.github.lefsurgith.target.feature.outbox.navigation.OutboxRoute
import io.github.lefsurgith.target.feature.search.navigation.SearchRoute
import io.github.lefsurgith.target.feature.swipe.navigation.SwipeRoute
import io.github.lefsurgith.target.feature.tracking.navigation.TrackingRoute
import kotlin.reflect.KClass

/** Bottom bar destinations, in the order of the application pipeline (search -> sort -> write -> send -> track). */
enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
) {
    SEARCH(SearchRoute, SearchRoute::class, Icons.Filled.Search, R.string.nav_search),
    SWIPE(SwipeRoute, SwipeRoute::class, Icons.Filled.ThumbUp, R.string.nav_swipe),
    LETTERS(LettersRoute, LettersRoute::class, Icons.Filled.Edit, R.string.nav_letters),
    OUTBOX(OutboxRoute, OutboxRoute::class, Icons.AutoMirrored.Filled.Send, R.string.nav_outbox),
    TRACKING(TrackingRoute, TrackingRoute::class, Icons.Filled.DateRange, R.string.nav_tracking),
}
