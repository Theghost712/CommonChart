package com.example.commonground

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.example.commonground.data.local.DEFAULT_ROOM_COLOR
import com.example.commonground.ui.theme.appIsDark
import com.example.commonground.ui.theme.ChatBgDark
import com.example.commonground.ui.theme.ChatBgLight
import com.example.commonground.data.local.DEFAULT_ROOM_STYLE
import com.example.commonground.data.local.RoomStyle
import com.example.commonground.data.local.RoomStyleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STYLE_TAG = "RoomStyle"

/** Preset background colours offered in the style sheet. */
private val RoomPalette = listOf(
    Color(0xFFFFFFFF),
    Color(0xFFFFF4E0),
    Color(0xFFE0F5EC),
    Color(0xFFDDEFFB),
    Color(0xFFEDE7FA),
    Color(0xFFFBE4EA),
    Color(0xFFF2EBDD),
    Color(0xFF2F3A4A),
    Color(0xFF141B2D),
    Color(0xFF1F3B2D)
)

/** Message box fills offered in the style sheet. */
val ComposerBoxPalette = listOf(
    Color(0xFFFFFFFF),
    Color(0xFFF0F2F5),
    Color(0xFFFFF4E0),
    Color(0xFFE0F5EC),
    Color(0xFFEDE7FA),
    Color(0xFF2F3A4A),
    Color(0xFF1F2C34)
)

/** Send button fills offered in the style sheet. */
val SendButtonPalette = listOf(
    Color(0xFF6554D9),
    Color(0xFF00A884),
    Color(0xFF1D9BF0),
    Color(0xFFF97316),
    Color(0xFFE11D48),
    Color(0xFF202033)
)

/** Shapes for the message box, keyed by the names stored in [RoomStyle.boxShape]. */
fun composerBoxShape(name: String?): Shape = when (name) {
    "rounded" -> RoundedCornerShape(16.dp)
    "square" -> RoundedCornerShape(4.dp)
    else -> RoundedCornerShape(50) // pill
}

/** Shapes for the send button, keyed by the names stored in [RoomStyle.sendShape]. */
fun sendButtonShape(name: String?): Shape = when (name) {
    "rounded" -> RoundedCornerShape(14.dp)
    "square" -> RoundedCornerShape(4.dp)
    else -> CircleShape
}

/** Text colour that reads on a fill colour: white on dark fills, black on light ones. */
fun readableOn(fill: Color): Color = if (fill.luminance() < 0.5f) Color.White else Color.Black

/** The round (or shaped) send button that replaces the text "Send" in the chat composer. */
@Composable
fun SendFab(enabled: Boolean, onClick: () -> Unit, color: Color, shape: Shape, modifier: Modifier = Modifier) {
    val label = t(R.string.send)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .background(if (enabled) color else color.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        SendIcon(tint = readableOn(color), modifier = Modifier.size(22.dp))
    }
}

/** A paper-plane send arrow, drawn so no icon library is needed. */
@Composable
fun SendIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.2f)
            lineTo(w * 0.9f, h * 0.5f)
            lineTo(w * 0.12f, h * 0.8f)
            lineTo(w * 0.3f, h * 0.5f)
            close()
        }
        drawPath(path, color = tint)
    }
}

/**
 * Text colour that stays readable on the room background.
 * Null means "use the theme's default colour".
 */
fun roomContentColor(style: RoomStyle, hasImage: Boolean): Color? = when {
    hasImage -> Color.White // the image is darkened by a scrim, so white text reads on it
    // The default room follows the app theme (light grey or near-black), so its text does too.
    style.backgroundColor == DEFAULT_ROOM_COLOR -> null
    style.backgroundColor != null -> {
        val background = Color(style.backgroundColor)
        if (background.luminance() < 0.5f) Color.White else Color.Black
    }
    else -> null
}

/** Parses "#RRGGBB" or "RRGGBB" into an opaque ARGB int, or null if it isn't a valid colour. */
fun parseHexColor(text: String): Int? {
    val hex = text.trim().removePrefix("#")
    if (!Regex("[0-9a-fA-F]{6}").matches(hex)) return null
    return (0xFF000000L or hex.toLong(16)).toInt()
}

/** Decodes a picked image, scaled down so large photos don't use much memory. */
private fun decodeRoomImage(context: Context, uri: Uri, maxSide: Int = 1080): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?.asImageBitmap()
} catch (e: Exception) {
    Log.w(STYLE_TAG, "Could not load room image $uri", e)
    null
}

/** The decoded background image for [imageUri], or null while loading or when there is none. */
@Composable
fun rememberRoomImage(imageUri: String?): ImageBitmap? {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(initialValue = null, imageUri) {
        value = if (imageUri == null) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeRoomImage(context, Uri.parse(imageUri)) }
        }
    }
    return image
}

/** Draws the room colour, then the picked image with a dark scrim for legibility. */
@Composable
fun RoomBackground(color: Int?, image: ImageBitmap?) {
    // The default room is a flat soft grey (light) / near-black (dark); a chosen colour is kept as is.
    val isDefault = color == DEFAULT_ROOM_COLOR
    val base = when {
        isDefault -> if (appIsDark()) ChatBgDark else ChatBgLight
        color != null -> Color(color)
        else -> MaterialTheme.colorScheme.background
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(base)
    ) {
        // A faint doodle pattern over the default background (it fades out on the dark one).
        if (image == null && isDefault) {
            WhatsAppDoodles()
        }
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
            )
        }
    }
}

/**
 * Bottom sheet where the user changes the room's colour and background image.
 * Every change is passed to [onChange] straight away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomStyleSheet(
    style: RoomStyle,
    onChange: (RoomStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var hexText by remember { mutableStateOf("") }
    val hexColor = parseHexColor(hexText)

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            RoomStyleStore.keepImageAccess(context, uri)
            onChange(style.copy(imageUri = uri.toString()))
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = t(R.string.room_style),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Text(t(R.string.background_colour), style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(RoomPalette) { swatch ->
                    val selected = style.backgroundColor == swatch.toArgb() && style.imageUri == null
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .clickable {
                                onChange(style.copy(backgroundColor = swatch.toArgb(), imageUri = null))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(if (swatch.luminance() < 0.5f) Color.White else Color.Black)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = hexText,
                onValueChange = { hexText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(t(R.string.own_colour)) },
                placeholder = { Text("#3A7BD5") },
                singleLine = true,
                isError = hexText.isNotBlank() && hexColor == null,
                supportingText = {
                    if (hexText.isNotBlank() && hexColor == null) {
                        Text(t(R.string.hex_hint))
                    }
                }
            )
            Button(
                onClick = {
                    hexColor?.let { onChange(style.copy(backgroundColor = it, imageUri = null)) }
                    hexText = ""
                },
                enabled = hexColor != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(t(R.string.use_colour))
            }

            HorizontalDivider()

            Text(t(R.string.background_image), style = MaterialTheme.typography.titleSmall)
            Button(
                onClick = { imagePicker.launch(arrayOf("image/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (style.imageUri == null) t(R.string.choose_photo) else t(R.string.choose_other_photo))
            }
            if (style.imageUri != null) {
                TextButton(
                    onClick = { onChange(style.copy(imageUri = null)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(t(R.string.remove_photo))
                }
            }

            HorizontalDivider()

            Text(t(R.string.room_message_box), style = MaterialTheme.typography.titleSmall)
            SwatchRow(
                palette = ComposerBoxPalette,
                selected = style.boxColor ?: ComposerBoxPalette.first().toArgb(),
                onPick = { onChange(style.copy(boxColor = it)) }
            )
            ShapeRow(
                options = listOf("pill" to R.string.shape_pill, "rounded" to R.string.shape_rounded, "square" to R.string.shape_square),
                selected = style.boxShape ?: "pill",
                onPick = { onChange(style.copy(boxShape = it)) }
            )

            Text(t(R.string.room_send_button), style = MaterialTheme.typography.titleSmall)
            SwatchRow(
                palette = SendButtonPalette,
                selected = style.sendColor ?: SendButtonPalette.first().toArgb(),
                onPick = { onChange(style.copy(sendColor = it)) }
            )
            ShapeRow(
                options = listOf("circle" to R.string.shape_circle, "rounded" to R.string.shape_rounded, "square" to R.string.shape_square),
                selected = style.sendShape ?: "circle",
                onPick = { onChange(style.copy(sendShape = it)) }
            )

            Text(t(R.string.room_preview), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ComposerPreview(style)

            HorizontalDivider()

            TextButton(
                onClick = { onChange(DEFAULT_ROOM_STYLE) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(t(R.string.reset_default))
            }
        }
    }
}

/** A row of colour swatches; the selected one shows a dot. Null selection means the default. */
@Composable
private fun SwatchRow(palette: List<Color>, selected: Int?, onPick: (Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(palette) { swatch ->
            val isSelected = selected == swatch.toArgb()
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .clickable { onPick(swatch.toArgb()) },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(readableOn(swatch))
                    )
                }
            }
        }
    }
}

@Composable
private fun ShapeRow(options: List<Pair<String, Int>>, selected: String, onPick: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            FilterChip(
                selected = selected == key,
                onClick = { onPick(key) },
                label = { Text(t(label)) }
            )
        }
    }
}

/** A small mock of the message box and send button, so the choices can be seen before leaving the sheet. */
@Composable
private fun ComposerPreview(style: RoomStyle) {
    val box = style.boxColor?.let { Color(it) } ?: Color.White
    val send = style.sendColor?.let { Color(it) } ?: Color(0xFF6554D9)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DEFAULT_ROOM_COLOR_COMPOSE)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(composerBoxShape(style.boxShape))
                .background(box)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(t(R.string.room_preview_message), color = readableOn(box), fontSize = 14.sp)
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(sendButtonShape(style.sendShape))
                .background(send),
            contentAlignment = Alignment.Center
        ) {
            SendIcon(tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

private val DEFAULT_ROOM_COLOR_COMPOSE = ChatBgLight

private val DOODLE_TILE = 96.dp

/**
 * The faint doodle pattern WhatsApp shows behind chats: small icons (circles, plus signs,
 * squiggles) tiled across the background, drawn in a slightly darker beige.
 */
@Composable
private fun WhatsAppDoodles() {
    val ink = Color(0x14000000)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val tile = DOODLE_TILE.toPx()
        val stroke = 1.5.dp.toPx()
        val cols = (size.width / tile).toInt() + 2
        val rows = (size.height / tile).toInt() + 2
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                // Deterministic variety: the same tile always draws the same doodle.
                val pick = ((col * 7 + row * 13) % 5)
                val cx = col * tile + tile * (0.3f + 0.4f * (((col * 37 + row * 11) % 10) / 10f))
                val cy = row * tile + tile * (0.3f + 0.4f * (((col * 13 + row * 29) % 10) / 10f))
                val r = tile * 0.09f
                when (pick) {
                    0 -> drawCircle(ink, radius = r, center = Offset(cx, cy), style = Stroke(stroke))
                    1 -> {
                        drawLine(ink, Offset(cx - r, cy), Offset(cx + r, cy), stroke)
                        drawLine(ink, Offset(cx, cy - r), Offset(cx, cy + r), stroke)
                    }
                    2 -> {
                        val path = Path().apply {
                            moveTo(cx - r * 1.5f, cy)
                            quadraticTo(cx - r * 0.75f, cy - r, cx, cy)
                            quadraticTo(cx + r * 0.75f, cy + r, cx + r * 1.5f, cy)
                        }
                        drawPath(path, ink, style = Stroke(stroke))
                    }
                    3 -> drawArc(
                        ink,
                        startAngle = 0f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(stroke)
                    )
                    else -> drawRect(
                        ink,
                        topLeft = Offset(cx - r * 0.7f, cy - r * 0.7f),
                        size = Size(r * 1.4f, r * 1.4f),
                        style = Stroke(stroke)
                    )
                }
            }
        }
    }
}
