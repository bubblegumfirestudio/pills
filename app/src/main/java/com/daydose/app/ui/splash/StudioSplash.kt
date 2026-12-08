package com.daydose.app.ui.splash

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.daydose.app.R
import com.daydose.app.ui.theme.Inter
import kotlinx.coroutines.delay

/** The Health division's splash colour, sampled from its logo (studio branding, approved 2026-12-07). */
private val SplashBackground = Color(0xFF01161C)
private val CreditColor = Color(0x99D8E6E8)

/** How long the logo stays when the app opens from the home screen. A tap skips it. */
private const val SHOW_MS = 1200L
private const val FADE_MS = 260

/**
 * The Bubblegum Fire Health Studio logo, shown over the app for a moment when it opens from the
 * home screen. The app loads underneath it, so it adds no wait of its own beyond [SHOW_MS], and
 * any tap skips it. It never shows over a dose alarm, which has its own screen.
 */
@Composable
fun StudioSplash(show: Boolean) {
    var visible by rememberSaveable { mutableStateOf(show) }
    val context = LocalContext.current
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    LaunchedEffect(visible) {
        if (visible) {
            delay(SHOW_MS)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(0)),
        exit = fadeOut(tween(if (reduceMotion) 0 else FADE_MS)),
    ) {
        LightSystemBarIcons()
        Box(
            Modifier
                .fillMaxSize()
                .background(SplashBackground)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { visible = false },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.bfs_health_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .widthIn(max = 460.dp)
                    .aspectRatio(768f / 512f)
                    .semantics { contentDescription = "Bubblegum Fire Health Studio" },
            )
            Text(
                "Founded by Justin Carney",
                color = CreditColor,
                fontFamily = Inter,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                letterSpacing = 0.4.sp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp),
            )
        }
    }
}

/** White status and navigation bar icons on the dark splash, put back to the app's own when it closes. */
@Composable
private fun LightSystemBarIcons() {
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = !dark
            controller?.isAppearanceLightNavigationBars = !dark
        }
    }
}
