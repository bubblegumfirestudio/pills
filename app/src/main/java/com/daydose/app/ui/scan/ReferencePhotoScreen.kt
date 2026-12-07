package com.daydose.app.ui.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.daydose.app.container
import com.daydose.app.data.Medication
import com.daydose.app.data.PhotoStore
import com.daydose.app.scan.DailyMedClient
import com.daydose.app.scan.ImageKind
import com.daydose.app.scan.LabelReader
import com.daydose.app.scan.LookupResult
import com.daydose.app.scan.ProductForm
import com.daydose.app.scan.RefCandidate
import com.daydose.app.ui.components.BigButton
import com.daydose.app.ui.components.PhotoThumb
import com.daydose.app.ui.components.SectionLabel
import com.daydose.app.ui.components.rememberPhotoViewer
import com.daydose.app.ui.meds.PhotoSlot
import com.daydose.app.ui.theme.Day
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A downloaded reference picture, kept so saving it needs no second download. */
private class Picture(val bytes: ByteArray, val bitmap: Bitmap)

private sealed interface RefState {
    data object Idle : RefState
    data class Searching(val what: String) : RefState
    data class Message(val text: String, val problem: Boolean) : RefState
    /** Several products share some markings: the person picks one, or keeps their own photo. */
    data class Choose(val candidates: List<RefCandidate>, val pictures: Map<RefCandidate, Picture>) : RefState
    data class Confirm(val candidate: RefCandidate, val imageIndex: Int, val picture: Picture?) : RefState
    data object Saved : RefState
}

/**
 * Finds the official picture of the exact product someone has, shows it next to their own photo,
 * and saves it only after they confirm it matches. With only a name and strength there is no way
 * to know which maker's product they have, so their own photo is kept.
 */
@Composable
fun ReferencePhotoScreen(medId: Long, refill: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()
    val viewer = rememberPhotoViewer()
    val client = remember { DailyMedClient() }

    var med by remember { mutableStateOf<Medication?>(null) }
    var ndc by remember { mutableStateOf("") }
    var imprint by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<RefState>(RefState.Idle) }
    var readingMarks by remember { mutableStateOf(false) }

    LaunchedEffect(medId) {
        med = c.db.medicationDao().get(medId)
        ndc = med?.ndc.orEmpty()
    }
    val m = med ?: return
    val form = ProductForm.of(m.form)
    val film = form == ProductForm.FILM
    val ownPhoto = m.pillPhoto.ifBlank { m.boxPhoto }
    val ownLabel = if (film) "Your film or wrapper" else "Your pill"

    suspend fun picture(url: String): Picture? = withContext(Dispatchers.IO) {
        val bytes = client.download(url) ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 900) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        bmp?.let { Picture(bytes, it) }
    }

    suspend fun show(result: LookupResult) {
        state = when (result) {
            is LookupResult.Failed -> RefState.Message(result.reason, problem = true)
            is LookupResult.NotFound -> RefState.Message(result.reason, problem = false)
            is LookupResult.Found -> {
                val specific = result.specific
                if (specific != null) {
                    RefState.Confirm(specific, 0, specific.images.firstOrNull()?.let { picture(it.url) })
                } else {
                    val pics = result.candidates.mapNotNull { cand -> cand.images.firstOrNull()?.let { img -> picture(img.url)?.let { cand to it } } }.toMap()
                    RefState.Choose(result.candidates, pics)
                }
            }
        }
    }

    fun searchNdc() {
        state = RefState.Searching("Looking up product code $ndc…")
        scope.launch {
            val r = withContext(Dispatchers.IO) { client.byNdc(ndc, preferPackage = !form.hasImprint) }
            // Remember a code the person corrected.
            if (ndc.isNotBlank() && ndc != m.ndc) {
                val updated = m.copy(ndc = ndc.trim())
                c.db.medicationDao().update(updated)
                med = updated
            }
            show(r)
        }
    }

    fun searchImprint() {
        state = RefState.Searching("Checking labels for ${m.name}…")
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                client.byImprint(m.name, imprint, "", form) { i, n -> state = RefState.Searching("Checking label $i of $n…") }
            }
            show(r)
        }
    }

    fun save(candidate: RefCandidate, picture: Picture) {
        scope.launch {
            val name = PhotoStore.importBytes(context, picture.bytes)
            if (name == null) {
                state = RefState.Message("Couldn't save that picture. Please try again.", problem = true)
                return@launch
            }
            val latest = c.db.medicationDao().get(m.id) ?: m
            if (latest.referencePhoto.isNotBlank()) PhotoStore.delete(context, latest.referencePhoto)
            val updated = latest.copy(
                referencePhoto = name,
                referenceInfo = candidate.description + " · Picture: " + DailyMedClient.SOURCE,
                ndc = latest.ndc.ifBlank { candidate.product.packageNdcs.firstOrNull().orEmpty() },
            )
            c.db.medicationDao().update(updated)
            med = updated
            state = RefState.Saved
        }
    }

    fun keepOwn() {
        scope.launch {
            // After a refill, an old reference may show the wrong product, so it's removed.
            if (refill && m.referencePhoto.isNotBlank()) {
                PhotoStore.delete(context, m.referencePhoto)
                val updated = m.copy(referencePhoto = "", referenceInfo = "")
                c.db.medicationDao().update(updated)
                med = updated
            }
            onDone()
        }
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background).imePadding()) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Day.colors.ink) }
            Column(Modifier.weight(1f)) {
                Text(if (refill) "Update photo for new refill" else "Find reference photo", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
                Text(m.displayName, style = MaterialTheme.typography.bodySmall, color = Day.colors.muted)
            }
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            when (val s = state) {
                is RefState.Confirm -> ConfirmMatch(
                    ownPhoto = ownPhoto, ownLabel = ownLabel, candidate = s.candidate, imageIndex = s.imageIndex, picture = s.picture,
                    onViewOwn = { viewer.show(ownPhoto, ownLabel) },
                    onNextImage = {
                        val next = (s.imageIndex + 1) % s.candidate.images.size
                        state = s.copy(imageIndex = next, picture = null)
                        scope.launch { state = s.copy(imageIndex = next, picture = picture(s.candidate.images[next].url)) }
                    },
                    onYes = { s.picture?.let { save(s.candidate, it) } },
                    onNo = ::keepOwn,
                )
                RefState.Saved -> {
                    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Day.colors.accent, modifier = Modifier.size(72.dp))
                        Text("Reference photo saved", style = MaterialTheme.typography.headlineSmall, color = Day.colors.ink)
                        Text(
                            "It shows next to your own photo on ${m.name}. If a refill ever looks different, use Update photo for new refill.",
                            style = MaterialTheme.typography.bodyLarge, color = Day.colors.muted, textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        BigButton("Done", onDone)
                    }
                }
                else -> {
                    // Your own photo, which is always kept.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel(if (refill) "Step 1: photo of the new refill" else ownLabel)
                        if (refill) {
                            Text(
                                if (film) "Take a new photo of the film's pouch or wrapper from this refill." else "Take a new photo of one pill from this refill.",
                                style = MaterialTheme.typography.bodyMedium, color = Day.colors.muted,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PhotoSlot(
                                if (film) "Film or wrapper" else "The pill", m.pillPhoto,
                                onChange = { name ->
                                    scope.launch {
                                        val latest = c.db.medicationDao().get(m.id) ?: m
                                        if (latest.pillPhoto.isNotBlank() && latest.pillPhoto != name) PhotoStore.delete(context, latest.pillPhoto)
                                        val updated = latest.copy(pillPhoto = name)
                                        c.db.medicationDao().update(updated)
                                        med = updated
                                    }
                                },
                                onView = { viewer.show(m.pillPhoto, ownLabel) },
                                modifier = Modifier.weight(1f),
                            )
                            if (m.referencePhoto.isNotBlank()) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PhotoThumb(m.referencePhoto, 400.dp, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))) {
                                        viewer.show(m.referencePhoto, "Current reference photo")
                                    }
                                    Text(
                                        if (refill) "Current reference. Replaced only when you confirm a new one." else "Current reference",
                                        style = MaterialTheme.typography.labelMedium, color = Day.colors.muted, textAlign = TextAlign.Center,
                                    )
                                }
                            } else Spacer(Modifier.weight(1f))
                        }
                    }

                    // Search by product code.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel(if (refill) "Step 2: find the new product" else "Search by product code (NDC)")
                        Text(
                            "The NDC is printed on the pharmacy label or the box, such as 0378-8767-93. It names the exact product and maker.",
                            style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                        )
                        RefField("Product code (NDC)", ndc, { v -> ndc = v.filter { it.isDigit() || it == '-' }.take(13) }, KeyboardType.Number)
                        OutlinedButton(
                            onClick = ::searchNdc, enabled = ndc.count { it.isDigit() } >= 10 && state !is RefState.Searching,
                            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text("Search by product code", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall) }
                    }

                    // Search by pill markings, for tablets and capsules only.
                    if (form.hasImprint) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel("Or search by the markings on the pill")
                            Text(
                                "Type the letters and numbers on both sides, such as M and N8. Check them with your glasses on, as they're easy to misread.",
                                style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
                            )
                            RefField("Markings", imprint, { imprint = it.take(30) }, KeyboardType.Text, KeyboardCapitalization.Characters)
                            if (m.pillPhoto.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        val f = PhotoStore.file(context, m.pillPhoto) ?: return@TextButton
                                        readingMarks = true
                                        scope.launch {
                                            val read = LabelReader.readMarkings(context, Uri.fromFile(f))
                                            readingMarks = false
                                            if (read.isNotBlank()) imprint = read
                                            else state = RefState.Message("Couldn't read the markings from your photo. Type them in instead.", problem = false)
                                        }
                                    },
                                    enabled = !readingMarks,
                                ) { Text(if (readingMarks) "Reading your photo…" else "Read the markings from my photo", color = Day.colors.accent) }
                            }
                            OutlinedButton(
                                onClick = ::searchImprint, enabled = imprint.any { it.isLetterOrDigit() } && state !is RefState.Searching,
                                shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) { Text("Search by markings", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall) }
                        }
                    } else if (film) {
                        Note(
                            "Films have no markings to search by, so the product code is the way to find one. The reference shows the official package picture.",
                            problem = false,
                        )
                    }

                    if (ndc.isBlank() && imprint.isBlank()) {
                        Note(
                            "With only the name and strength, we can't tell which maker's product you have, so your own photo is kept. " +
                                "Add the product code" + (if (form.hasImprint) " or the pill's markings" else "") + " to find an exact match.",
                            problem = false,
                        )
                    }

                    when (s) {
                        is RefState.Searching -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(color = Day.colors.accent, modifier = Modifier.size(28.dp))
                            Text(s.what, style = MaterialTheme.typography.bodyLarge, color = Day.colors.ink)
                        }
                        is RefState.Message -> Note(s.text, s.problem)
                        is RefState.Choose -> ChooseCandidate(s) { cand -> state = RefState.Confirm(cand, 0, s.pictures[cand]) }
                        else -> Unit
                    }

                    Text(
                        "Reference pictures come from DailyMed, the U.S. National Library of Medicine's database of official drug labels. " +
                            "Only the product code, the medicine name and the markings are sent. Your photos stay on your phone.",
                        style = MaterialTheme.typography.labelSmall, color = Day.colors.muted,
                    )
                    TextButton(onClick = ::keepOwn, modifier = Modifier.fillMaxWidth()) {
                        Text(if (refill && m.referencePhoto.isNotBlank()) "Remove the old reference and keep only my photo" else "Keep only my own photo", color = Day.colors.accent)
                    }
                }
            }
            Spacer(Modifier.height(8.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun RefField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = capitalization),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Day.colors.card, unfocusedContainerColor = Day.colors.card,
            focusedBorderColor = Day.colors.accent, unfocusedBorderColor = Day.colors.line,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Note(text: String, problem: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (problem) Day.colors.warnBg else Day.colors.accentSoft).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(if (problem) Icons.Rounded.ErrorOutline else Icons.Rounded.Info, contentDescription = null, tint = if (problem) Day.colors.warnInk else Day.colors.accent)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (problem) Day.colors.warnInk else Day.colors.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun RemotePicture(picture: Picture?, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(Day.colors.card), contentAlignment = Alignment.Center) {
        if (picture == null) CircularProgressIndicator(color = Day.colors.accent, modifier = Modifier.size(28.dp))
        else Image(picture.bitmap.asImageBitmap(), contentDescription = "Reference picture", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun ChooseCandidate(s: RefState.Choose, onPick: (RefCandidate) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Note(
            "No pill matched every marking. These share some of them. If one is clearly yours, tap it to compare. " +
                "If you're not sure, keep your own photo and check with your pharmacist.",
            problem = true,
        )
        s.candidates.forEach { cand ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Day.colors.card)
                    .border(1.5.dp, Day.colors.line, RoundedCornerShape(16.dp)).clickable { onPick(cand) }.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                RemotePicture(s.pictures[cand], Modifier.size(72.dp))
                Text(cand.description, style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ConfirmMatch(
    ownPhoto: String,
    ownLabel: String,
    candidate: RefCandidate,
    imageIndex: Int,
    picture: Picture?,
    onViewOwn: () -> Unit,
    onNextImage: () -> Unit,
    onYes: () -> Unit,
    onNo: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            if (candidate.exact) "Is this the same as yours?" else "Compare carefully",
            style = MaterialTheme.typography.titleLarge, color = Day.colors.ink,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ownPhoto.isNotBlank()) {
                    PhotoThumb(ownPhoto, 400.dp, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)), onClick = onViewOwn)
                } else {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Day.colors.card), contentAlignment = Alignment.Center) {
                        Text("No photo yet", style = MaterialTheme.typography.labelMedium, color = Day.colors.muted)
                    }
                }
                Text(ownLabel, style = MaterialTheme.typography.labelMedium, color = Day.colors.ink)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RemotePicture(picture, Modifier.fillMaxWidth().aspectRatio(1f))
                val kind = candidate.images.getOrNull(imageIndex)?.kind
                Text(if (kind == ImageKind.PACKAGE) "Official package" else "Official pill", style = MaterialTheme.typography.labelMedium, color = Day.colors.ink)
            }
        }
        Text(candidate.description, style = MaterialTheme.typography.bodyMedium, color = Day.colors.ink)
        if (candidate.images.size > 1) {
            TextButton(onClick = onNextImage) {
                Text("Show another picture (${imageIndex + 1} of ${candidate.images.size})", color = Day.colors.accent)
            }
        }
        Text(
            "Picture: ${DailyMedClient.SOURCE}. Makers' pictures can differ slightly in color from the real thing.",
            style = MaterialTheme.typography.labelSmall, color = Day.colors.muted,
        )
        BigButton("Yes, it matches. Save it", onYes, enabled = picture != null)
        OutlinedButton(onClick = onNo, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("No, keep my own photo", color = Day.colors.ink, style = MaterialTheme.typography.titleSmall)
        }
        Text(
            "If your medicine doesn't match what you expected, check with your pharmacist before taking it.",
            style = MaterialTheme.typography.bodySmall, color = Day.colors.muted,
        )
    }
}
