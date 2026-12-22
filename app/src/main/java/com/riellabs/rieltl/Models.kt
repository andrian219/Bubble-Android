package com.riellabs.rieltl

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BubbleStyle(
    val pad: Float = 5f,
    val fontScale: Float = 100f,
    val blur: Float = 3f,
    val outline: Boolean = true,
    val fontKey: String = "comic",
    val angle: Float = 0f
)

data class DialogBubble(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val original: String,
    val translated: String,
    val bgColorHex: String = "#FFFFFF",
    val textColorHex: String = "#000000",
    val customStyle: BubbleStyle? = null,
    val jenis: String = "balon",
    val sudahHapus: Boolean = false
)

data class BrushStroke(
    val points: List<Pair<Float, Float>>,
    val size: Float,
    val colorInt: Int
)

data class ComicPage(
    val name: String,
    val bitmap: Bitmap,
    val bubbles: List<DialogBubble> = emptyList(),
    val eraserStrokes: List<BrushStroke> = emptyList()
)


data class KunciSendiri(
    val nama: String,
    val kunci: String
)

object MediaHelper {
    fun bitmapToBase64(bitmap: Bitmap, maksSisi: Int = 1100, kualitas: Int = 82): String {
        // Salinan kirim diperkecil (sisi terpanjang maks 1100, JPEG 82) supaya
        // unggahan ringan di jaringan lambat. Bitmap asli halaman TIDAK diubah
        // dan TIDAK di-recycle di sini. Lembar manhwa memakai maksSisi 4000
        // supaya strip 900x4000 terkirim utuh.
        val maks = maksSisi
        val terpanjang = max(bitmap.width, bitmap.height)
        val kirim = if (terpanjang > maks) {
            val rasio = maks.toFloat() / terpanjang.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * rasio).roundToInt().coerceAtLeast(1),
                (bitmap.height * rasio).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        kirim.compress(Bitmap.CompressFormat.JPEG, kualitas, out)
        if (kirim !== bitmap) kirim.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun scaleBitmapIfNeeded(src: Bitmap, maxDimension: Int = 1600): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxDimension) return src
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val newW = (src.width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (src.height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, newW, newH, true)
        if (scaled != src) src.recycle()
        return scaled
    }

    fun loadUriToPages(context: Context, uri: Uri, displayName: String): List<ComicPage> {
        val mime = context.contentResolver.getType(uri) ?: ""
        val isPdf = mime == "application/pdf" || displayName.lowercase().endsWith(".pdf")
        if (!isPdf) {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Gagal membaca berkas gambar.")
            val rawBmp = stream.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalStateException("Format gambar tidak didukung.")
            val bmp = scaleBitmapIfNeeded(rawBmp, 1600)
            return listOf(ComicPage(name = displayName, bitmap = bmp))
        }

        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Gagal membuka berkas PDF.")
        val result = mutableListOf<ComicPage>()
        val baseName = displayName.substringBeforeLast('.')
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val maxPages = min(renderer.pageCount, 60)
                for (i in 0 until maxPages) {
                    renderer.openPage(i).use { page ->
                        val scale = min(2.5f, max(0.5f, 1200f / page.width.toFloat()))
                        val w = (page.width * scale).roundToInt()
                        val h = (page.height * scale).roundToInt()
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        result.add(ComicPage(name = "$baseName-halaman-${i + 1}.jpg", bitmap = bmp))
                    }
                }
            }
        }
        return result
    }

    fun saveBitmapToDownloads(context: Context, bitmap: Bitmap, fileName: String, format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG, kualitas: Int = 90) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, if (format == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Bubble")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Gagal membuat file di folder Downloads.")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(format, kualitas, out)
        }
    }

    fun savePagesAsPdf(
        context: Context,
        pages: List<ComicPage>,
        globalStyle: BubbleStyle,
        docName: String,
        kualitas: Int = 90,
        skala: Float = 1f,
        manhwa: Boolean = false
    ) {
        // PDF disusun manual dengan gambar JPEG di dalamnya supaya berkasnya
        // kecil. Alat PDF bawaan Android menyimpan gambar halaman tanpa
        // kompresi, sehingga hasilnya bisa belasan MB.
        val gambarJpeg = ArrayList<ByteArray>()
        val ukuran = ArrayList<Pair<Int, Int>>()
        pages.forEach { page ->
            val rendered = Bitmap.createBitmap(
                (page.bitmap.width * skala).toInt().coerceAtLeast(1),
                (page.bitmap.height * skala).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            val c = Canvas(rendered)
            if (skala != 1f) c.scale(skala, skala)
            renderPageToAndroidCanvas(
                canvas = c,
                context = context,
                page = page,
                globalStyle = globalStyle,
                selectedIdx = -1,
                showGuides = false,
                eraserPreview = null,
                manhwa = manhwa
            )
            val baos = java.io.ByteArrayOutputStream()
            rendered.compress(Bitmap.CompressFormat.JPEG, kualitas, baos)
            gambarJpeg.add(baos.toByteArray())
            ukuran.add(rendered.width to rendered.height)
            rendered.recycle()
        }

        val out = java.io.ByteArrayOutputStream()
        val offsets = ArrayList<Long>()
        fun tulisTeks(s: String) {
            out.write(s.toByteArray(Charsets.US_ASCII))
        }
        fun mulaiObjek(nomor: Int) {
            while (offsets.size < nomor) offsets.add(0L)
            offsets[nomor - 1] = out.size().toLong()
            tulisTeks("$nomor 0 obj\n")
        }
        val jumlahObjek = 2 + gambarJpeg.size * 3
        tulisTeks("%PDF-1.4\n")
        mulaiObjek(1)
        tulisTeks("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        mulaiObjek(2)
        val anak = (0 until gambarJpeg.size).joinToString(" ") { "${3 + it * 3} 0 R" }
        tulisTeks("<< /Type /Pages /Count ${gambarJpeg.size} /Kids [$anak] >>\nendobj\n")
        gambarJpeg.forEachIndexed { i, jpg ->
            val (w, h) = ukuran[i]
            val objHalaman = 3 + i * 3
            val objIsi = objHalaman + 1
            val objGambar = objHalaman + 2
            mulaiObjek(objHalaman)
            tulisTeks("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] /Resources << /XObject << /Im$i $objGambar 0 R >> >> /Contents $objIsi 0 R >>\nendobj\n")
            val isi = "q\n$w 0 0 $h 0 0 cm\n/Im$i Do\nQ\n"
            mulaiObjek(objIsi)
            tulisTeks("<< /Length ${isi.length} >>\nstream\n")
            tulisTeks(isi)
            tulisTeks("endstream\nendobj\n")
            mulaiObjek(objGambar)
            tulisTeks("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpg.size} >>\nstream\n")
            out.write(jpg)
            tulisTeks("\nendstream\nendobj\n")
        }
        val posisiXref = out.size().toLong()
        tulisTeks("xref\n0 ${jumlahObjek + 1}\n")
        tulisTeks("0000000000 65535 f \n")
        for (n in 1..jumlahObjek) {
            tulisTeks(String.format("%010d 00000 n \n", offsets[n - 1]))
        }
        tulisTeks("trailer\n<< /Size ${jumlahObjek + 1} /Root 1 0 R >>\nstartxref\n$posisiXref\n%%EOF\n")

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Bubble_" + java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date()) + ".pdf")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Bubble")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Gagal membuat file PDF di Downloads.")
        context.contentResolver.openOutputStream(uri)?.use { it.write(out.toByteArray()) }
    }
}
