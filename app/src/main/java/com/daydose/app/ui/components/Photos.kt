package com.daydose.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daydose.app.data.Medication
import com.daydose.app.data.PhotoStore
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loads a stored photo off the main thread, downsampled to about [maxPx] pixels. */
@Composable
fun rememberPhoto(name: String, maxPx: Int): Bitmap? {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = null, name, maxPx) {
        value = if (name.isBlank()) null else withContext(Dispatchers.IO) { PhotoStore.loadThumb(context, name, maxPx) }
    }
    return bmp
}

/** A square, rounded photo. Shows nothing while loading. */
@Composable
fun PhotoThumb(name: String, size: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp = rememberPhoto(name, px)
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Day.colors.line)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        }
    }
}

/** The medication's pill photo if it has one, otherwise its drawn pill icon. */
@Composable
fun MedImage(med: Medication, size: Dp = 40.dp, modifier: Modifier = Modifier, onDark: Boolean = false) {
    if (med.pillPhoto.isNotBlank()) PhotoThumb(med.pillPhoto, size, modifier)
    else if (med.referencePhoto.isNotBlank()) PhotoThumb(med.referencePhoto, size, modifier)
    else PillIcon(med.shape, med.color, modifier, size = size, onDark = onDark)
}

/** Full-screen view of a photo, so small print on a bottle can be read. */
@Composable
fun PhotoViewer(name: String, caption: String, onDismiss: () -> Unit) {
    val bmp = rememberPhoto(name, 2000)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(Day.colors.card).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(caption, style = MaterialTheme.typography.titleLarge, color = Day.colors.ink)
            if (bmp != null) {
                Image(
                    bmp.asImageBitmap(), contentDescription = caption, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(16.dp)),
                )
            }
            TextButton(onClick = onDismiss) { Text("Close", style = MaterialTheme.typography.titleMedium, color = Day.colors.accent) }
        }
    }
}

/** Remembers which photo, if any, is open full screen. */
class PhotoViewerState {
    var open by mutableStateOf<Pair<String, String>?>(null)
    fun show(name: String, caption: String) { if (name.isNotBlank()) open = name to caption }
}

@Composable
fun rememberPhotoViewer(): PhotoViewerState {
    val state = remember { PhotoViewerState() }
    state.open?.let { (name, caption) -> PhotoViewer(name, caption) { state.open = null } }
    return state
}
