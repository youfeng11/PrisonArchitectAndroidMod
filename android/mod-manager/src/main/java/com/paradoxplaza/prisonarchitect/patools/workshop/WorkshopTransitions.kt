package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.navigation3.ui.LocalNavAnimatedContentScope

internal val LocalWorkshopTransition = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal enum class WorkshopSharedPart { Container, Cover, Title }
private data class WorkshopSharedKey(val id: String, val part: WorkshopSharedPart)

/** Stable item keys let Navigation 3 reverse the same transform, including predictive back. */
@Composable
internal fun Modifier.workshopSharedBounds(id: String, part: WorkshopSharedPart): Modifier {
    val shape = MaterialTheme.shapes.large
    // The image leaves its parent Card while shared. Keep its own clip at both endpoints.
    val coverClip = if (part == WorkshopSharedPart.Cover) Modifier.clip(shape) else Modifier
    val scope = LocalWorkshopTransition.current ?: return then(coverClip)
    val visibility = LocalNavAnimatedContentScope.current
    val shared = with(scope) {
        val content = rememberSharedContentState(WorkshopSharedKey(id, part))
        if (part == WorkshopSharedPart.Cover) this@workshopSharedBounds.sharedElement(
            sharedContentState = content,
            animatedVisibilityScope = visibility,
            boundsTransform = { _, _ -> tween(400, easing = FastOutSlowInEasing) },
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(shape),
        ) else this@workshopSharedBounds.sharedBounds(
            sharedContentState = content,
            animatedVisibilityScope = visibility,
            enter = if (part == WorkshopSharedPart.Container) fadeIn(tween(200, delayMillis = 100)) else fadeIn(tween(400)),
            exit = if (part == WorkshopSharedPart.Container) fadeOut(tween(100)) else fadeOut(tween(400)),
            boundsTransform = { _, _ -> tween(400, easing = FastOutSlowInEasing) },
            resizeMode = if (part == WorkshopSharedPart.Title)
                SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Fit, Alignment.TopStart)
            else SharedTransitionScope.ResizeMode.scaleToBounds(),
            zIndexInOverlay = if (part == WorkshopSharedPart.Title) 2f else 0f,
            clipInOverlayDuringTransition = OverlayClip(if (part == WorkshopSharedPart.Title) RectangleShape else shape),
        )
    }
    return shared.then(coverClip)
}
