package app.locker.vault.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Circular profile picture with a letter fallback. The stored avatar is a small JPEG encoded as
 * Base64 inside the encrypted vault profile, so it never exists in the clear on disk.
 */
@Composable
fun ProfileAvatar(
    avatarBase64: String?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(avatarBase64) { avatarBase64?.let(::decodeAvatarBase64) }
    val initial = name.trim().take(1).uppercase().ifBlank { "L" }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.4f).sp
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

fun decodeAvatarBase64(value: String): Bitmap? = runCatching {
    decodeSampledBitmap(Base64.decode(value, Base64.DEFAULT), 512, 512)
}.getOrNull()

/**
 * Reads a gallery image, centre-crops it to a square and returns a compact Base64 JPEG suitable
 * for the encrypted profile payload. Runs off the main thread; returns null when the image
 * cannot be read or decoded.
 */
suspend fun avatarBase64FromUri(
    context: Context,
    uri: Uri,
    sizePx: Int = 512
): String? = withContext(Dispatchers.IO) {
    runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@runCatching null
        val decoded = decodeSampledBitmap(raw, sizePx, sizePx) ?: return@runCatching null
        val side = minOf(decoded.width, decoded.height)
        if (side <= 0) return@runCatching null
        val square = Bitmap.createBitmap(
            decoded,
            (decoded.width - side) / 2,
            (decoded.height - side) / 2,
            side,
            side
        )
        val scaled = if (side > sizePx) {
            Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
        } else {
            square
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}
