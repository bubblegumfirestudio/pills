package com.daydose.app.ui.meds

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.daydose.app.data.PhotoStore
import com.daydose.app.ui.components.PhotoThumb
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.launch
import java.io.File

/**
 * One photo spot on the medication form. Uses the phone's own camera app and the system
 * photo picker, so Daydose needs no camera or storage permission at all.
 */
@Composable
fun PhotoSlot(label: String, photo: String, onChange: (String) -> Unit, onView: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Survives the app being closed by Android while the camera is open.
    var capturePath by rememberSaveable { mutableStateOf("") }

    fun importFrom(uri: Uri, cleanup: File?) {
        working = true
        scope.launch {
            val name = PhotoStore.import(context, uri)
            cleanup?.delete()
            working = false
            if (name != null) onChange(name) else error = "Couldn't use that photo. Please try again."
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = capturePath.takeIf { it.isNotBlank() }?.let(::File)
        capturePath = ""
        if (ok && f != null && f.length() > 0) {
            importFrom(Uri.fromFile(f), f)
        } else {
            f?.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importFrom(uri, null)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Day.colors.card)
                .border(1.5.dp, Day.colors.line, RoundedCornerShape(18.dp))
                .clickable { if (photo.isBlank()) choosing = true else onView() },
            contentAlignment = Alignment.Center,
        ) {
            when {
                working -> CircularProgressIndicator(color = Day.colors.accent)
                photo.isNotBlank() -> PhotoThumb(photo, size = 400.dp, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(32.dp))
                    Text("Add photo", style = MaterialTheme.typography.labelLarge, color = Day.colors.accent)
                }
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Day.colors.ink, textAlign = TextAlign.Center)
        if (photo.isNotBlank()) {
            TextButton(onClick = { choosing = true }) { Text("Change", color = Day.colors.accent) }
        }
    }

    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            choosing = false
                            val (file, uri) = PhotoStore.newCaptureUri(context)
                            capturePath = file.path
                            val started = runCatching { camera.launch(uri) }.isSuccess
                            if (!started) {
                                file.delete(); capturePath = ""
                                error = "No camera app was found. Choose a photo from your gallery instead."
                            }
                        },
                        shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = Day.colors.accent)
                        Text("  Take a photo", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                    }
                    OutlinedButton(
                        onClick = {
                            choosing = false
                            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = Day.colors.accent)
                        Text("  Choose from gallery", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
                    }
                    if (photo.isNotBlank()) {
                        TextButton(onClick = { choosing = false; onChange("") }, modifier = Modifier.padding(top = 4.dp)) {
                            Text("Remove photo", color = Day.colors.danger)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }

    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}
