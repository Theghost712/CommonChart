package com.example.commonground

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.PersonSearchItem
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File

/** The steps of the Add status screen, like WhatsApp's: pick from the gallery, preview, write text, or build a layout. */
private enum class ComposerStep { GALLERY, PREVIEW, TEXT, LAYOUT, VOICE, MUSIC, AI }

/** One photo or video the user picked. [file] is set when the app built the picture itself (a layout). */
private data class ComposerMedia(
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Int,
    val file: File? = null,
    val isAudio: Boolean = false,
    val title: String = "",
    val fileName: String = "",
)

/** A row of the phone's gallery. */
private data class GalleryItem(val uri: Uri, val isVideo: Boolean, val durationMs: Int, val folder: String, val addedAt: Long)

private const val MAX_STATUS_VIDEO_MS = 60_000
private const val MAX_LAYOUT_PHOTOS = 6
private const val MIN_LAYOUT_PHOTOS = 2
private const val MAX_GALLERY_ITEMS = 500
private const val UPLOAD_MAX_SIDE = 1920
private const val PREVIEW_MAX_SIDE = 1440

private val ComposerInk = Color(0xFF111B21)
private val ComposerMuted = Color(0xFF667781)
private val ComposerTint = Color(0xFFF0F2F5)

/** The font a text status uses. The keys match Story.FONTS on the server. */
internal fun statusFontFamily(key: String): FontFamily = when (key) {
    "serif" -> FontFamily.Serif
    "script" -> FontFamily.Cursive
    "mono" -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

internal fun statusFontWeight(key: String): FontWeight = if (key == "bold") FontWeight.Black else FontWeight.SemiBold

private val STATUS_FONTS = listOf("sans", "serif", "script", "mono", "bold")

private fun fontLabel(key: String): String = when (key) {
    "serif" -> t(R.string.status_font_serif)
    "script" -> t(R.string.status_font_script)
    "mono" -> t(R.string.status_font_mono)
    "bold" -> t(R.string.status_font_bold)
    else -> t(R.string.status_font_sans)
}

private fun colourLabel(key: String): String = when (key) {
    "sunset" -> t(R.string.status_colour_sunset)
    "ocean" -> t(R.string.status_colour_ocean)
    "forest" -> t(R.string.status_colour_forest)
    "night" -> t(R.string.status_colour_night)
    "rose" -> t(R.string.status_colour_rose)
    "sun" -> t(R.string.status_colour_sun)
    "mint" -> t(R.string.status_colour_mint)
    "plum" -> t(R.string.status_colour_plum)
    "sand" -> t(R.string.status_colour_sand)
    "navy" -> t(R.string.status_colour_navy)
    "coral" -> t(R.string.status_colour_coral)
    else -> t(R.string.status_colour_violet)
}

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** True when the app may read at least some of the gallery (including "selected photos only"). */
private fun hasGalleryAccess(context: Context): Boolean =
    mediaPermissions().any { context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

private fun formatDuration(ms: Int): String {
    val seconds = ms / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** Reads the gallery: photos and videos up to the status length, newest first. Runs off the main thread. */
private fun loadGallery(context: Context): List<GalleryItem> {
    val resolver = context.contentResolver
    val items = ArrayList<GalleryItem>()
    resolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED),
        null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val folderColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
        while (cursor.moveToNext() && items.size < MAX_GALLERY_ITEMS) {
            items += GalleryItem(
                uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idColumn)),
                isVideo = false,
                durationMs = 0,
                folder = cursor.getString(folderColumn).orEmpty(),
                addedAt = cursor.getLong(dateColumn),
            )
        }
    }
    resolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION
        ),
        null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val folderColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
        val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        while (cursor.moveToNext() && items.size < MAX_GALLERY_ITEMS * 2) {
            val duration = cursor.getLong(durationColumn)
            // Longer videos can't be a status, so they are left out of the grid.
            if (duration <= 0 || duration > MAX_STATUS_VIDEO_MS) continue
            items += GalleryItem(
                uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idColumn)),
                isVideo = true,
                durationMs = duration.toInt(),
                folder = cursor.getString(folderColumn).orEmpty(),
                addedAt = cursor.getLong(dateColumn),
            )
        }
    }
    return items.sortedByDescending { it.addedAt }.take(MAX_GALLERY_ITEMS)
}

/** Reads a picture with its rotation applied, scaled so its longest side is at most [maxSide]. */
private fun decodeOriented(context: Context, uri: Uri, maxSide: Int): Bitmap? {
    // Reading only the size returns no bitmap (null is expected here), so only the stream is checked.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val sizeStream = context.contentResolver.openInputStream(uri) ?: return null
    sizeStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val orientation = context.contentResolver.openInputStream(uri)?.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
    }
    if (matrix.isIdentity) return decoded
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated != decoded) decoded.recycle()
    return rotated
}

/** A photo as a JPEG for upload: upright, at most [UPLOAD_MAX_SIDE], on a white background (no transparency). */
private fun uploadJpeg(context: Context, uri: Uri): ByteArray? {
    val source = decodeOriented(context, uri, UPLOAD_MAX_SIDE) ?: return null
    val flat = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    Canvas(flat).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(source, 0f, 0f, null)
    }
    source.recycle()
    val out = ByteArrayOutputStream()
    flat.compress(Bitmap.CompressFormat.JPEG, 92, out)
    flat.recycle()
    return out.toByteArray()
}

/** Builds one picture from 2 to 6 photos on a 9:16 canvas (1080x1920). Each row shares the height; a row with fewer photos spreads wider, so no cell is left empty. */
private fun composeLayout(context: Context, uris: List<Uri>): File {
    val count = uris.size
    val columns = when {
        count <= 2 -> count
        count <= 4 -> 2
        else -> 3
    }
    val rows = (count + columns - 1) / columns
    val width = 1080
    val height = 1920
    val gap = 12
    val rowHeight = (height - gap * (rows - 1)) / rows
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    uris.forEachIndexed { index, uri ->
        val source = decodeOriented(context, uri, PREVIEW_MAX_SIDE) ?: return@forEachIndexed
        val row = index / columns
        val col = index % columns
        val inRow = minOf(columns, count - row * columns)
        val cellWidth = (width - gap * (inRow - 1)) / inRow
        val left = col * (cellWidth + gap)
        val top = row * (rowHeight + gap)
        val scale = maxOf(cellWidth.toFloat() / source.width, rowHeight.toFloat() / source.height)
        val cropWidth = cellWidth / scale
        val cropHeight = rowHeight / scale
        val cropLeft = (source.width - cropWidth) / 2f
        val cropTop = (source.height - cropHeight) / 2f
        canvas.drawBitmap(
            source,
            Rect(cropLeft.toInt(), cropTop.toInt(), (cropLeft + cropWidth).toInt(), (cropTop + cropHeight).toInt()),
            Rect(left, top, left + cellWidth, top + rowHeight),
            paint
        )
        source.recycle()
    }
    val file = File(context.cacheDir, "shared/status_layout.jpg")
    file.parentFile?.mkdirs()
    file.outputStream().use { output.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    output.recycle()
    return file
}

/** Duration of a picked video in milliseconds, or 0 when unknown. */
private fun videoDurationMs(context: Context, uri: Uri): Int {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
    } catch (_: Exception) {
        0
    } finally {
        retriever.release()
    }
}

private fun loadThumbnail(context: Context, uri: Uri): ImageBitmap? = try {
    if (Build.VERSION.SDK_INT >= 29) {
        context.contentResolver.loadThumbnail(uri, Size(240, 240), null).asImageBitmap()
    } else {
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })
        }?.asImageBitmap()
    }
} catch (_: Exception) {
    null
}

@Composable
private fun ComposerTool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(76.dp).clickable(onClick = onClick).padding(vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(ComposerTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = ComposerInk)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.sp, color = ComposerInk, maxLines = 1)
    }
}

/** One gallery square. Videos show their length in the corner. */
@Composable
private fun GalleryTile(item: GalleryItem, order: Int?, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, item.uri) {
        value = withContext(Dispatchers.IO) { loadThumbnail(context, item.uri) }
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .padding(1.dp)
            .background(ComposerTint)
            .clickable(onClick = onClick),
    ) {
        bitmap?.let {
            Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (item.isVideo) {
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(formatDuration(item.durationMs), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (order != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(UpdatesGreen)
                    .border(1.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("$order", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** The picture of a chosen photo, upright and scaled for the preview. */
@Composable
private fun ChosenPhoto(media: ComposerMedia) {
    val context = LocalContext.current
    // null while loading; otherwise whether the photo could be opened, and the picture if so.
    val result by produceState<Pair<Boolean, ImageBitmap?>?>(initialValue = null, media.uri, media.file) {
        value = withContext(Dispatchers.IO) {
            val bitmap = decodeOriented(context, media.uri, PREVIEW_MAX_SIDE)
            (bitmap != null) to bitmap?.asImageBitmap()
        }
    }
    val loaded = result
    val picture = loaded?.second
    when {
        loaded == null -> CircularProgressIndicator(color = ComposerMuted, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        picture != null -> Image(bitmap = picture, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else -> Text(t(R.string.status_photo_failed), color = ComposerMuted, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
    }
}

/** A video's first frame with its length, for the preview. */
@Composable
private fun BoxScope.ChosenVideo(media: ComposerMedia) {
    val context = LocalContext.current
    val frame by produceState<ImageBitmap?>(initialValue = null, media.uri) {
        value = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, media.uri)
                retriever.getFrameAtTime(0)?.asImageBitmap()
            } catch (_: Exception) {
                null
            } finally {
                retriever.release()
            }
        }
    }
    frame?.let { Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    Row(
        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(formatDuration(media.durationMs), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The audience chips and the people picker, shared by the preview and text steps. */
@Composable
private fun AudienceSection(
    audience: String,
    onAudience: (String) -> Unit,
    namedPeople: List<PersonSearchItem>,
    onNamedPeople: (List<PersonSearchItem>) -> Unit,
) {
    Text(t(R.string.story_audience), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ComposerMuted)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(selected = audience == "followers", onClick = { onAudience("followers") }, label = { Text(t(R.string.story_audience_followers)) })
        FilterChip(selected = audience == "close_friends", onClick = { onAudience("close_friends") }, label = { Text(t(R.string.story_audience_close)) })
        FilterChip(selected = audience == "except", onClick = { onAudience("except") }, label = { Text(t(R.string.story_audience_except)) })
        FilterChip(selected = audience == "only", onClick = { onAudience("only") }, label = { Text(t(R.string.story_audience_only)) })
    }
    if (audience == "except" || audience == "only") {
        StoryPeoplePicker(
            title = t(if (audience == "except") R.string.story_hide_from else R.string.story_share_with),
            selected = namedPeople,
            onChange = onNamedPeople
        )
    }
}

/**
 * Add status: a full-screen page, white like WhatsApp's status editor. The steps are the gallery
 * (with Camera, Text and Layout above it), a preview of the chosen photo or video, the text
 * editor, and the layout builder.
 */
@Composable
fun StoryComposer(startAsText: Boolean = false, onDismiss: () -> Unit, onPosted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(if (startAsText) ComposerStep.TEXT else ComposerStep.GALLERY) }
    var media by remember { mutableStateOf<ComposerMedia?>(null) }
    var galleryItems by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var folder by remember { mutableStateOf<String?>(null) }
    var folderMenu by remember { mutableStateOf(false) }
    var galleryAccess by remember { mutableStateOf(hasGalleryAccess(context)) }
    var layoutPicks by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var caption by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var background by remember { mutableStateOf("violet") }
    var font by remember { mutableStateOf("sans") }
    var showFonts by remember { mutableStateOf(false) }
    var showColours by remember { mutableStateOf(false) }
    var audience by remember { mutableStateOf("followers") }
    var namedPeople by remember { mutableStateOf<List<PersonSearchItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var tooLong by remember { mutableStateOf(false) }

    val cameraFile = remember { File(context.cacheDir, "shared/status_camera.jpg").also { it.parentFile?.mkdirs() } }
    val cameraUri = remember { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cameraFile) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        galleryAccess = hasGalleryAccess(context)
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) {
            media = ComposerMedia(cameraUri, isVideo = false, durationMs = 0)
            step = ComposerStep.PREVIEW
        }
    }
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val isVideo = context.contentResolver.getType(uri)?.startsWith("video/") == true
            val duration = if (isVideo) videoDurationMs(context, uri) else 0
            if (isVideo && (duration <= 0 || duration > MAX_STATUS_VIDEO_MS)) {
                tooLong = true
            } else {
                media = ComposerMedia(uri, isVideo, duration)
                step = ComposerStep.PREVIEW
            }
        }
    }

    LaunchedEffect(galleryAccess) {
        if (galleryAccess) galleryItems = withContext(Dispatchers.IO) { loadGallery(context) }
    }

    val folders = remember(galleryItems) { galleryItems.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted() }
    val shownItems = if (folder == null) galleryItems else galleryItems.filter { it.folder == folder }
    val canPost = !busy && when (step) {
        ComposerStep.TEXT -> text.isNotBlank()
        ComposerStep.PREVIEW -> media != null
        else -> false
    }

    fun post() {
        busy = true
        error = ""
        scope.launch {
            try {
                val plain = "text/plain".toMediaType()
                val typeValue: String
                var filePart: MultipartBody.Part? = null
                var durationValue = 0
                var fileName = "story"
                var titleValue = ""
                if (step == ComposerStep.TEXT) {
                    typeValue = "text"
                } else {
                    val chosen = media ?: return@launch
                    val bytes: ByteArray
                    val mime: String
                    if (chosen.isAudio) {
                        typeValue = "audio"
                        bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(chosen.uri)?.use { it.readBytes() } } ?: run {
                            error = t(R.string.story_post_failed)
                            return@launch
                        }
                        mime = context.contentResolver.getType(chosen.uri) ?: "audio/mp4"
                        durationValue = chosen.durationMs
                        fileName = chosen.fileName.ifBlank { "voice.m4a" }
                        titleValue = chosen.title
                    } else if (chosen.isVideo) {
                        typeValue = "video"
                        bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(chosen.uri)?.use { it.readBytes() } } ?: run {
                            error = t(R.string.story_post_failed)
                            return@launch
                        }
                        mime = context.contentResolver.getType(chosen.uri) ?: "video/mp4"
                        durationValue = chosen.durationMs
                    } else {
                        typeValue = "image"
                        bytes = withContext(Dispatchers.IO) {
                            chosen.file?.readBytes() ?: uploadJpeg(context, chosen.uri)
                        } ?: run {
                            error = t(R.string.story_post_failed)
                            return@launch
                        }
                        mime = "image/jpeg"
                    }
                    filePart = MultipartBody.Part.createFormData(
                        name = "file",
                        filename = fileName,
                        body = bytes.toRequestBody(mime.toMediaType())
                    )
                }
                val body = if (step == ComposerStep.TEXT) text.trim() else caption.trim()
                val named = audience == "except" || audience == "only"
                if (audience == "only" && namedPeople.isEmpty()) {
                    error = t(R.string.story_choose_people)
                    return@launch
                }
                val response = ApiClient.service.createStory(
                    mediaType = typeValue.toRequestBody(plain),
                    text = body.toRequestBody(plain),
                    background = background.toRequestBody(plain),
                    audience = audience.toRequestBody(plain),
                    audienceUserIds = if (named) namedPeople.joinToString(",") { it.id.toString() }.toRequestBody(plain) else null,
                    font = font.toRequestBody(plain),
                    durationMs = if (durationValue > 0) durationValue.toString().toRequestBody(plain) else null,
                    title = titleValue.toRequestBody(plain),
                    file = filePart
                )
                if (response.isSuccessful) {
                    onPosted()
                } else {
                    error = t(R.string.story_post_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = t(R.string.story_post_failed)
            } finally {
                busy = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        MaterialTheme(colorScheme = lightColorScheme()) {
            Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    // Top bar. Back goes one step; the close button leaves the composer.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (step) {
                            ComposerStep.GALLERY -> IconButton(onClick = { if (!busy) onDismiss() }) {
                                Icon(Icons.Filled.Close, contentDescription = t(R.string.close), tint = ComposerInk)
                            }
                            else -> IconButton(onClick = {
                                if (busy) return@IconButton
                                if (step == ComposerStep.TEXT && startAsText) {
                                    onDismiss()
                                } else {
                                    step = ComposerStep.GALLERY
                                }
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t(R.string.status_back), tint = ComposerInk)
                            }
                        }
                        Text(
                            when (step) {
                                ComposerStep.LAYOUT -> t(R.string.status_layout)
                                ComposerStep.VOICE -> t(R.string.status_tool_voice)
                                ComposerStep.MUSIC -> t(R.string.status_tool_music)
                                ComposerStep.AI -> t(R.string.status_tool_ai)
                                ComposerStep.PREVIEW -> t(R.string.status_preview)
                                else -> t(R.string.share_moment)
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ComposerInk,
                            modifier = Modifier.weight(1f)
                        )
                        if (step == ComposerStep.LAYOUT) {
                            TextButton(
                                enabled = layoutPicks.size >= MIN_LAYOUT_PHOTOS && !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        val file = withContext(Dispatchers.IO) { composeLayout(context, layoutPicks) }
                                        media = ComposerMedia(Uri.fromFile(file), isVideo = false, durationMs = 0, file = file)
                                        step = ComposerStep.PREVIEW
                                        busy = false
                                    }
                                }
                            ) { Text(t(R.string.status_layout_next), fontWeight = FontWeight.SemiBold) }
                        }
                        if (step == ComposerStep.TEXT) {
                            IconButton(onClick = { showFonts = !showFonts; showColours = false }) {
                                Text("Aa", color = if (showFonts) UpdatesGreen else ComposerInk, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            }
                            IconButton(onClick = { showColours = !showColours; showFonts = false }) {
                                Icon(Icons.Filled.Palette, contentDescription = t(R.string.status_colour), tint = if (showColours) UpdatesGreen else ComposerInk)
                            }
                        }
                    }

                    when (step) {
                        ComposerStep.GALLERY -> {
                            // WhatsApp-style tools first, then the gallery grid.
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ComposerTool(Icons.Filled.CameraAlt, t(R.string.status_camera)) { cameraLauncher.launch(cameraUri) }
                                ComposerTool(Icons.Filled.TextFields, t(R.string.story_tab_text)) { step = ComposerStep.TEXT }
                                ComposerTool(Icons.Filled.Dashboard, t(R.string.status_layout)) { step = ComposerStep.LAYOUT }
                                ComposerTool(Icons.Filled.MusicNote, t(R.string.status_tool_music)) { step = ComposerStep.MUSIC }
                                ComposerTool(Icons.Filled.Mic, t(R.string.status_tool_voice)) { step = ComposerStep.VOICE }
                                ComposerTool(Icons.Filled.AutoAwesome, t(R.string.status_tool_ai)) { step = ComposerStep.AI }
                            }
                            if (!galleryAccess) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(t(R.string.status_access_needed), color = ComposerMuted, textAlign = TextAlign.Center)
                                    Spacer(Modifier.height(12.dp))
                                    Button(onClick = { permissionLauncher.launch(mediaPermissions()) }) { Text(t(R.string.status_allow_access)) }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick = {
                                        systemPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                    }) { Text(t(R.string.status_choose_from_phone)) }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box {
                                        TextButton(onClick = { folderMenu = true }) {
                                            Text(folder ?: t(R.string.status_recents), color = ComposerInk, fontWeight = FontWeight.SemiBold)
                                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = ComposerInk)
                                        }
                                        DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                                            DropdownMenuItem(text = { Text(t(R.string.status_recents)) }, onClick = { folder = null; folderMenu = false })
                                            folders.forEach { name ->
                                                DropdownMenuItem(text = { Text(name) }, onClick = { folder = name; folderMenu = false })
                                            }
                                        }
                                    }
                                }
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3),
                                    modifier = Modifier.fillMaxWidth().weight(1f)
                                ) {
                                    items(shownItems, key = { it.uri.toString() }) { item ->
                                        GalleryTile(item, order = null) {
                                            media = ComposerMedia(item.uri, item.isVideo, item.durationMs)
                                            step = ComposerStep.PREVIEW
                                        }
                                    }
                                }
                            }
                        }

                        ComposerStep.LAYOUT -> {
                            Text(
                                t(R.string.status_layout_pick),
                                color = ComposerMuted,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            val images = galleryItems.filter { !it.isVideo }.let { list ->
                                if (folder == null) list else list.filter { it.folder == folder }
                            }
                            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxWidth().weight(1f)) {
                                items(images, key = { it.uri.toString() }) { item ->
                                    val order = layoutPicks.indexOf(item.uri).takeIf { it >= 0 }?.plus(1)
                                    GalleryTile(item, order = order) {
                                        layoutPicks = when {
                                            order != null -> layoutPicks.filter { it != item.uri }
                                            layoutPicks.size < MAX_LAYOUT_PHOTOS -> layoutPicks + item.uri
                                            else -> layoutPicks
                                        }
                                    }
                                }
                            }
                            if (layoutPicks.size < MIN_LAYOUT_PHOTOS) {
                                Text(
                                    t(R.string.status_layout_min),
                                    color = ComposerMuted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }

                        ComposerStep.VOICE -> VoiceRecorder { uri, durationMs ->
                            media = ComposerMedia(uri, isVideo = false, durationMs = durationMs, isAudio = true, fileName = "voice.m4a", title = t(R.string.status_voice_title))
                            step = ComposerStep.PREVIEW
                        }
                        ComposerStep.MUSIC -> MusicPicker { track ->
                            media = ComposerMedia(
                                track.uri,
                                isVideo = false,
                                durationMs = track.durationMs,
                                isAudio = true,
                                title = track.title.ifBlank { track.fileName },
                                fileName = track.fileName.ifBlank { "track.mp3" },
                            )
                            step = ComposerStep.PREVIEW
                        }
                        ComposerStep.AI -> AiPictureStep { uri ->
                            media = ComposerMedia(uri, isVideo = false, durationMs = 0)
                            step = ComposerStep.PREVIEW
                        }
                        ComposerStep.PREVIEW -> {
                            val chosen = media
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(ComposerTint),
                                contentAlignment = Alignment.Center
                            ) {
                                if (chosen != null) {
                                    when {
                                        chosen.isAudio -> AudioClip(chosen.uri, chosen.title, chosen.durationMs, onDark = false)
                                        chosen.isVideo -> ChosenVideo(chosen)
                                        else -> ChosenPhoto(chosen)
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(ComposerTint)
                                        .padding(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    BasicTextField(
                                        value = caption,
                                        onValueChange = { caption = it.take(500) },
                                        textStyle = TextStyle(color = ComposerInk, fontSize = 15.sp),
                                        cursorBrush = SolidColor(UpdatesGreen),
                                        modifier = Modifier.fillMaxWidth(),
                                        decorationBox = { inner ->
                                            if (caption.isEmpty()) {
                                                Text(t(R.string.story_caption), color = ComposerMuted, fontSize = 15.sp)
                                            }
                                            inner()
                                        }
                                    )
                                }
                                AudienceSection(audience, { audience = it }, namedPeople, { namedPeople = it })
                            }
                        }

                        ComposerStep.TEXT -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(STORY_BACKGROUNDS[background] ?: StoryAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicTextField(
                                    value = text,
                                    onValueChange = { text = it.take(500) },
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 28.sp,
                                        fontFamily = statusFontFamily(font),
                                        fontWeight = statusFontWeight(font),
                                        textAlign = TextAlign.Center
                                    ),
                                    cursorBrush = SolidColor(Color.White),
                                    keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    decorationBox = { inner ->
                                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            if (text.isEmpty()) {
                                                Text(
                                                    t(R.string.story_text_hint),
                                                    color = Color.White.copy(alpha = 0.7f),
                                                    fontSize = 28.sp,
                                                    fontFamily = statusFontFamily(font),
                                                    fontWeight = statusFontWeight(font),
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }
                            if (showFonts) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    STATUS_FONTS.forEach { key ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { font = key }) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(if (font == key) ComposerInk else ComposerTint),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "Aa",
                                                    color = if (font == key) Color.White else ComposerInk,
                                                    fontFamily = statusFontFamily(key),
                                                    fontWeight = statusFontWeight(key),
                                                    fontSize = 16.sp
                                                )
                                            }
                                            Text(fontLabel(key), fontSize = 11.sp, color = ComposerMuted)
                                        }
                                    }
                                }
                            }
                            if (showColours) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    STORY_BACKGROUNDS.forEach { (key, colour) ->
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(if (background == key) ComposerInk else Color.Transparent)
                                                .clickable(onClickLabel = colourLabel(key)) { background = key }
                                                .padding(3.dp)
                                                .clip(CircleShape)
                                                .background(colour),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (background == key) {
                                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AudienceSection(audience, { audience = it }, namedPeople, { namedPeople = it })
                            }
                        }
                    }

                    // Send button and any error, shown on the preview and text steps.
                    if (step == ComposerStep.PREVIEW || step == ComposerStep.TEXT) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            if (error.isNotBlank()) {
                                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.weight(1f))
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(if (canPost) UpdatesGreen else UpdatesGreen.copy(alpha = 0.4f))
                                        .clickable(enabled = canPost) { post() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (busy) {
                                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = t(R.string.story_post), tint = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (tooLong) {
        AlertDialog(
            onDismissRequest = { tooLong = false },
            text = { Text(t(R.string.status_video_too_long)) },
            confirmButton = { TextButton(onClick = { tooLong = false }) { Text(t(R.string.close)) } }
        )
    }
}
