package com.example.commonground

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * QR codes for invite links, made on this phone (no network). [qrModules] is the pure part, so
 * the matrix can be checked on the JVM; [QrCodeImage] turns it into a picture.
 */

/** Dark modules of a QR code for [text], as a [size] x [size] grid, row by row. */
fun qrModules(text: String, size: Int): BooleanArray {
    val matrix = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        size,
        size,
        mapOf(EncodeHintType.MARGIN to 1)
    )
    return BooleanArray(size * size) { i -> matrix.get(i % size, i / size) }
}

/** A black-on-white QR code for [text], shown at [side]. */
@Composable
fun QrCodeImage(text: String, side: Dp, modifier: Modifier = Modifier) {
    val bitmap = remember(text) {
        val px = 512
        val modules = qrModules(text, px)
        val pixels = IntArray(px * px) { i -> if (modules[i]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        Bitmap.createBitmap(pixels, px, px, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(side)
    )
}
