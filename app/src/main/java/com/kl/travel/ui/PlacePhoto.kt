package com.kl.travel.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kl.travel.net.MapsKey
import com.kl.travel.net.PlacePhotoClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private sealed interface PhotoState {
    data object Loading : PhotoState
    /** No key set, so no attempt was made yet — stays quiet; the key-entry flow already explains this. */
    data object None : PhotoState
    /** A real attempt was made and Google simply has no photo indexed for this place — not an error. */
    data object NotFound : PhotoState
    data class Ready(val bmp: ImageBitmap, val credit: String?) : PhotoState
    data class Failed(val msg: String) : PhotoState
}

/**
 * Photo of a named place (lodging, a restaurant, any other activity) so it's easy to spot. Cached after the first load.
 * [noun] is only used to word the "couldn't load" message ("lodging photo", "restaurant photo", "place photo"...).
 */
@Composable
fun PlacePhoto(name: String, address: String, noun: String = "place", modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    // Reading MapsKey.version (a Compose state) subscribes this composable to key changes, so saving or
    // clearing the key anywhere in the app (Settings, first-run setup) retries the photo right here — no
    // need to leave this screen and come back.
    val keyVersion = MapsKey.version
    var state by remember(name, address, keyVersion) { mutableStateOf<PhotoState>(PhotoState.Loading) }

    LaunchedEffect(name, address, keyVersion) {
        if (MapsKey.effective(ctx) == null) { state = PhotoState.None; return@LaunchedEffect }
        state = withContext(Dispatchers.IO) {
            PlacePhotoClient.fetch(ctx, name, address).fold(
                onSuccess = { p ->
                    val bmp = p?.let { decode(it.file.path) }
                    if (p != null && bmp != null) PhotoState.Ready(bmp.asImageBitmap(), p.credit) else PhotoState.NotFound
                },
                onFailure = { PhotoState.Failed(it.message ?: "Couldn't load the $noun photo.") },
            )
        }
    }

    when (val s = state) {
        is PhotoState.Ready -> Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Image(s.bmp, "Photo of $name", Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            Text("Photo: ${s.credit ?: "Google Maps"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is PhotoState.Failed -> Text(
            if (s.msg.contains("limit reached")) s.msg
            else "${s.msg} (${noun.replaceFirstChar { it.titlecase(Locale.US) }} photos need Places API (New) enabled on your key.)",
            modifier, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
        )
        PhotoState.NotFound -> Text(
            "No photo found for this $noun on Google.", modifier,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PhotoState.Loading, PhotoState.None -> Unit
    }
}

private fun decode(path: String): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1600) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}
