package com.regis.estoquecarro.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max

/**
 * Fotos ficam em filesDir/photos. Cada foto é reduzida para no máximo 1600 px no maior lado
 * (JPEG) e corrigida pela orientação EXIF. As listas carregam miniaturas via Coil, que reduz
 * a imagem para o tamanho exibido, então a rolagem continua leve.
 */
class PhotoStore(private val context: Context) {
    val dir: File = File(context.filesDir, "photos").apply { mkdirs() }

    fun ensureDir() { dir.mkdirs() }

    fun file(name: String): File = File(dir, name)

    fun delete(name: String?) {
        if (name != null) file(name).delete()
    }

    /** Importa de qualquer Uri (galeria ou arquivo temporário da câmera). Retorna o nome do arquivo salvo. */
    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        ensureDir()
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalStateException("Não foi possível abrir a imagem.")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalStateException("Imagem inválida.")

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalStateException("Não foi possível ler a imagem.")

        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
        }
        val longest = max(bmp.width, bmp.height)
        if (longest > MAX_SIDE) {
            val s = MAX_SIDE.toFloat() / longest
            m.postScale(s, s)
        }
        if (!m.isIdentity) {
            val t = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (t !== bmp) bmp.recycle()
            bmp = t
        }
        val name = UUID.randomUUID().toString() + ".jpg"
        file(name).outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 88, out) }
        bmp.recycle()
        name
    }

    companion object { const val MAX_SIDE = 1600 }
}
