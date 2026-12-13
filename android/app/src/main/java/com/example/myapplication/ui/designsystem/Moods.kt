package com.moodify.app.ui.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import com.moodify.app.ui.theme.MoodHues

/**
 * A mood the listener can start from: a label, a search query, an icon, a hue and a shape
 * (IMPROVEMENT_PLAN 3.5 R4: each mood owns a colour and a shape).
 */
data class MoodOption(
    val id: String,
    val label: String,
    val query: String,
    val icon: ImageVector,
    val hue: Color,
    /** Names YouTube Music uses for the same mood in "Moods & genres", best match first. */
    val catalogTitles: List<String> = listOf(label),
    /** The word the mood mix searches with: "Arijit Singh {keyword} songs". */
    val keyword: String = label.lowercase(),
    val shape: Shape = CircleShape,
)

/** Shapes that make each mood recognisable without its name. */
private object MoodShapes {
    val blob: Shape = RoundedCornerShape(topStartPercent = 60, topEndPercent = 40, bottomEndPercent = 55, bottomStartPercent = 45)
    val square: Shape = RoundedCornerShape(22)
    val diamond: Shape = CutCornerShape(50)
    val circle: Shape = CircleShape
    val hexagon: Shape = CutCornerShape(28)
    val leaf: Shape = RoundedCornerShape(topStartPercent = 50, bottomEndPercent = 50)
    val arch: Shape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50)
    val drop: Shape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 50, bottomStartPercent = 10)
    val crescent: Shape = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50, topEndPercent = 12, bottomEndPercent = 50)
}

val MoodOptions = listOf(
    MoodOption("chill", "Chill", "chill vibes", Icons.Rounded.Spa, MoodHues[2], listOf("Chill", "Relax"), keyword = "chill", shape = MoodShapes.blob),
    MoodOption("focus", "Focus", "deep focus music", Icons.Rounded.Psychology, MoodHues[4], keyword = "lofi focus", shape = MoodShapes.square),
    MoodOption("energy", "Energy", "high energy hits", Icons.Rounded.Bolt, MoodHues[3], listOf("Energy boosters", "Energize", "Energy"), keyword = "energetic", shape = MoodShapes.diamond),
    MoodOption("romance", "Romance", "romantic songs", Icons.Rounded.Favorite, MoodHues[5], listOf("Romance", "Romantic"), keyword = "romantic", shape = MoodShapes.circle),
    MoodOption("party", "Party", "party anthems", Icons.Rounded.Celebration, MoodHues[0], listOf("Party", "Feel good"), keyword = "party", shape = MoodShapes.hexagon),
    MoodOption("workout", "Workout", "workout music", Icons.Rounded.FitnessCenter, MoodHues[1], keyword = "workout", shape = MoodShapes.leaf),
    MoodOption("roadtrip", "Road trip", "road trip songs", Icons.Rounded.DirectionsCar, MoodHues[6], listOf("Commute", "Road trip"), keyword = "road trip", shape = MoodShapes.arch),
    MoodOption("heartbreak", "Heartbreak", "sad songs", Icons.Rounded.HeartBroken, MoodHues[7], listOf("Sad", "Heartbreak"), keyword = "sad", shape = MoodShapes.drop),
    MoodOption("sleep", "Sleep", "sleep music", Icons.Rounded.Bedtime, MoodHues[4], keyword = "soft sleep", shape = MoodShapes.crescent),
)

/** Moods with the listener's favourites first, in the order they picked them. */
fun orderedMoods(favoriteIds: List<String>): List<MoodOption> {
    val favorites = favoriteIds.mapNotNull { id -> MoodOptions.firstOrNull { it.id == id } }
    return favorites + MoodOptions.filterNot { it in favorites }
}

/** True when a "Moods & genres" tile is one of Moodify's own moods (shown once, as a mood). */
fun isMoodTile(title: String): Boolean =
    MoodOptions.any { mood -> mood.catalogTitles.any { it.equals(title.trim(), ignoreCase = true) } }
