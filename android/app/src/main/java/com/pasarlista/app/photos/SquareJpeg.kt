package com.pasarlista.app.photos

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream

/** Recorta al centro en cuadrado, endereza según EXIF y reduce a size×size JPEG (≈30 KB). */
fun squareJpeg(resolver: ContentResolver, uri: Uri, size: Int = 400): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
    val decoded = resolver.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("No se pudo leer la imagen")

    val rotation = resolver.openInputStream(uri)!!.use {
        when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }
    val side = minOf(decoded.width, decoded.height)
    val matrix = Matrix().apply {
        postRotate(rotation)
        val s = size.toFloat() / side
        postScale(s, s)
    }
    val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side, matrix, true)
    return ByteArrayOutputStream().use { out ->
        square.compress(Bitmap.CompressFormat.JPEG, 82, out)
        out.toByteArray()
    }
}
