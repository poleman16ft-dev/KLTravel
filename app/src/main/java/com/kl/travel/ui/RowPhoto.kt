package com.kl.travel.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kl.travel.data.Categories
import com.kl.travel.data.ItemKind
import com.kl.travel.data.TripItem
import com.kl.travel.work.FlightUpdater
import com.kl.travel.net.UserPhotos
import com.kl.travel.net.MapsKey
import com.kl.travel.net.PlacePhotoClient
import com.kl.travel.net.TransportImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 5.14.0 (King Louie: "If the activity or transportation or lodging has a picture make sure the picture is displayed in the
 * timeline section as well as the other tabs"). The same picture the detail screen shows -- the place for lodging and
 * activities, the plane / ferry / train / your own photo for transport -- now also shows on its row in Timeline, Transport
 * and Activities (Lodging's cards already had it). Rows only show a picture that loaded: no "no photo" or error text in lists.
 */
object RowPhotos {
    enum class Kind { PLACE, TRANSPORT, NONE }

    fun kindOf(i: TripItem): Kind = when {
        (i.kind == ItemKind.HOTEL_IN || i.kind == ItemKind.HOTEL_OUT) && i.location.isNotBlank() -> Kind.PLACE
        i.isFlight || Categories.isTransport(i) -> Kind.TRANSPORT
        Categories.wantsPlacePhoto(i) -> Kind.PLACE
        else -> Kind.NONE
    }

    /** The picture for a row, from the same caches the detail screen fills; null when there isn't one. */
    suspend fun load(ctx: Context, vm: TravelViewModel, i: TripItem): ImageBitmap? = withContext(Dispatchers.IO) {
        when (kindOf(i)) {
            Kind.NONE -> null
            Kind.PLACE -> {
                val name = if (i.kind == ItemKind.HOTEL_IN || i.kind == ItemKind.HOTEL_OUT) i.location else i.location.ifBlank { i.title }
                val hit = PlacePhotoClient.cached(ctx, name, i.address)
                    ?: if (MapsKey.effective(ctx) != null) PlacePhotoClient.fetch(ctx, name, i.address).getOrNull() else null
                hit?.let { decodeScaled(it.file.path)?.asImageBitmap() }
            }
            Kind.TRANSPORT -> {
                val source = TransportImages.forItem(i, FlightUpdater.plane(vm.prefs, i.id))
                (resolve(ctx, UserPhotos.itemFile(ctx, i.id), source, vm.prefs.myVehicle) as? TransportShot.Ready)?.bmp
            }
        }
    }
}

@Composable
internal fun RowPhoto(vm: TravelViewModel, item: TripItem, modifier: Modifier = Modifier) {
    if (RowPhotos.kindOf(item) == RowPhotos.Kind.NONE) return
    val ctx = LocalContext.current
    val keyVersion = MapsKey.version
    var bmp by remember(item.id, item.location, item.address) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id, item.location, item.address, keyVersion) {
        bmp = runCatching { (vm.rowPhotoLoader ?: { c, i -> RowPhotos.load(c, vm, i) })(ctx, item) }.getOrNull()
    }
    bmp?.let {
        Image(it, "Photo of ${item.location.ifBlank { item.title }}",
            modifier.padding(top = 6.dp).fillMaxWidth().height(140.dp).clip(RoundedCornerShape(10.dp)).testTag("row_photo_${item.id}"),
            contentScale = ContentScale.Crop)
    }
}
