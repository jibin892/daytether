package com.personalhealth

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

internal fun profileThumbnail(resolver: ContentResolver, uri: Uri): String {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0)
    val longest = maxOf(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (longest / options.inSampleSize > 512) options.inSampleSize *= 2
    val orientation = runCatching { resolver.openInputStream(uri)!!.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val source = resolver.openInputStream(uri)!!.use { requireNotNull(BitmapFactory.decodeStream(it, null, options)) }
    val side = minOf(source.width, source.height)
    val matrix = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
        val scale = minOf(256, side).toFloat() / side
        postScale(scale, scale)
    }
    val square = Bitmap.createBitmap(source, (source.width-side)/2, (source.height-side)/2, side, side, matrix, true)
    return ByteArrayOutputStream().use {
        check(square.compress(Bitmap.CompressFormat.JPEG, 82, it))
        Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
    }
}
