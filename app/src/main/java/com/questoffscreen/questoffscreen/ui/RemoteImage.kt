package com.questoffscreen.questoffscreen.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.questoffscreen.questoffscreen.R
import com.questoffscreen.questoffscreen.core.QuestOffscreenApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer

/**
 * A picture from the server, as wide as the screen at most, loaded with the
 * app's own HTTP client: a spinner while it loads, and a note if it can't be.
 *
 * @param description what TalkBack says it is; "Picture" if there's none.
 */
@Composable
fun RemoteImage(
    url: String,
    description: String?,
    modifier: Modifier = Modifier,
) {
    // produceState runs the loading while the picture is on screen, and
    // starts again for a new address.
    val picture by produceState<Result<Bitmap>?>(null, url) { value = load(url) }
    val spoken = description ?: stringResource(R.string.picture)
    val shown = picture
    when {
        shown == null -> {
            Box(modifier.fillMaxWidth().heightIn(min = 200.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(32.dp))
            }
        }

        shown.isSuccess -> {
            Image(
                shown.getOrThrow().asImageBitmap(),
                contentDescription = spoken,
                contentScale = ContentScale.FillWidth,
                modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
            )
        }

        else -> {
            StatusMessage(
                stringResource(R.string.picture_failed),
                R.drawable.ic_error,
                MaterialTheme.colorScheme.onSurfaceVariant,
                modifier.semantics {
                    contentDescription = spoken
                    role = Role.Image
                },
            )
        }
    }
}

/** The largest a picture is decoded, in pixels on its longer side: plenty for a phone's screen. */
private const val LARGEST_SIDE = 2048

/** Fetches and decodes a picture, shrinking a large one as it's decoded so it can't use up the phone's memory. */
private suspend fun load(url: String): Result<Bitmap> =
    withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).build()
            val bytes =
                QuestOffscreenApi.defaultHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    response.body.bytes()
                }
            Result.success(decodePicture(bytes))
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: IllegalArgumentException) {
            // OkHttp's refusal of an address it can't use.
            Result.failure(error)
        }
    }

/**
 * Decodes a picture the right way up, shrinking a large one as it's decoded.
 * ImageDecoder turns a photo as its EXIF orientation says: a phone held
 * upright saves its photos sideways with a note to turn them, which
 * BitmapFactory ignores. Throws an IOException (ImageDecoder's
 * DecodeException is one) if the bytes aren't a picture.
 */
internal fun decodePicture(bytes: ByteArray): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        var sample = 1
        while (maxOf(info.size.width, info.size.height) / sample > LARGEST_SIDE) sample *= 2
        decoder.setTargetSampleSize(sample)
        // In ordinary memory, as BitmapFactory gave, rather than the
        // graphics card's, which can't be read back pixel by pixel.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
