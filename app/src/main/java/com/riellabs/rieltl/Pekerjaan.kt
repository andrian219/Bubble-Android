package com.riellabs.rieltl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class InfoPekerjaan(
    val id: String,
    val nama: String,
    val dibuat: Long,
    val jumlahHalaman: Int,
    val sidik: String = ""
)

data class HasilMuat(
    val pages: List<ComicPage>,
    val halamanIni: Int,
    val gayaUmum: BubbleStyle,
    val sidik: String = ""
)

object PenyimpanPekerjaan {

    private fun folderInduk(context: Context) = File(context.filesDir, "pekerjaan")

    private fun styleKeJson(s: BubbleStyle): JSONObject = JSONObject().apply {
        put("pad", s.pad.toDouble())
        put("fontScale", s.fontScale.toDouble())
        put("blur", s.blur.toDouble())
        put("outline", s.outline)
        put("fontKey", s.fontKey)
        put("angle", s.angle.toDouble())
    }

    private fun jsonKeStyle(o: JSONObject?): BubbleStyle {
        if (o == null) return BubbleStyle()
        return BubbleStyle(
            pad = o.optDouble("pad", 5.0).toFloat(),
            fontScale = o.optDouble("fontScale", 100.0).toFloat(),
            blur = o.optDouble("blur", 3.0).toFloat(),
            outline = o.optBoolean("outline", true),
            fontKey = o.optString("fontKey", "comic"),
            angle = o.optDouble("angle", 0.0).toFloat()
        )
    }

    private fun bubbleKeJson(b: DialogBubble): JSONObject = JSONObject().apply {
        put("x", b.x.toDouble())
        put("y", b.y.toDouble())
        put("w", b.w.toDouble())
        put("h", b.h.toDouble())
        put("original", b.original)
        put("translated", b.translated)
        put("bg", b.bgColorHex)
        put("teks", b.textColorHex)
        put("jenis", b.jenis)
        put("sudahHapus", b.sudahHapus)
        if (b.customStyle != null) put("gaya", styleKeJson(b.customStyle))
    }

    private fun jsonKeBubble(o: JSONObject): DialogBubble = DialogBubble(
        x = o.optDouble("x", 0.0).toFloat(),
        y = o.optDouble("y", 0.0).toFloat(),
        w = o.optDouble("w", 0.0).toFloat(),
        h = o.optDouble("h", 0.0).toFloat(),
        original = o.optString("original", ""),
        translated = o.optString("translated", ""),
        bgColorHex = o.optString("bg", "#FFFFFF"),
        textColorHex = o.optString("teks", "#000000"),
        customStyle = if (o.has("gaya")) jsonKeStyle(o.getJSONObject("gaya")) else null,
        jenis = o.optString("jenis", "balon"),
        sudahHapus = o.optBoolean("sudahHapus", false)
    )

    fun daftar(context: Context): List<InfoPekerjaan> {
        val induk = folderInduk(context)
        if (!induk.exists()) return emptyList()
        val hasil = mutableListOf<InfoPekerjaan>()
        induk.listFiles()?.forEach { dir ->
            val metaFile = File(dir, "meta.json")
            if (!metaFile.exists()) return@forEach
            try {
                val meta = JSONObject(metaFile.readText())
                hasil.add(
                    InfoPekerjaan(
                        id = dir.name,
                        nama = meta.optString("nama", dir.name),
                        dibuat = meta.optLong("dibuat", 0L),
                        jumlahHalaman = meta.optJSONArray("halaman")?.length() ?: 0,
                        sidik = meta.optString("sidik", "")
                    )
                )
            } catch (e: Exception) {
                // simpanan rusak dilewati
            }
        }
        return hasil.sortedByDescending { it.dibuat }
    }

    /**
     * Sidik materi pekerjaan: hash gambar halaman pertama + jumlah halaman.
     * Dipakai mengenali impor ulang chapter/manga yang sama supaya simpanan
     * lama yang diperbarui, bukan berkas baru yang dibuat.
     */
    fun hitungSidik(pages: List<ComicPage>): String {
        val pertama = pages.firstOrNull() ?: return ""
        val baos = java.io.ByteArrayOutputStream()
        pertama.bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val hash = md.digest(baos.toByteArray()).joinToString("") { "%02x".format(it) }
        return hash + "-" + pages.size
    }

    fun simpan(
        context: Context,
        nama: String,
        pages: List<ComicPage>,
        halamanIni: Int,
        gayaUmum: BubbleStyle,
        idPakai: String? = null,
        sidikPakai: String = ""
    ): InfoPekerjaan {
        val dibuat = System.currentTimeMillis()
        val id = idPakai ?: dibuat.toString()
        val dir = File(folderInduk(context), id)
        dir.mkdirs()
        val namaTertulis = mutableSetOf<String>()
        val arrHalaman = JSONArray()
        pages.forEachIndexed { i, page ->
            val namaBerkas = "hal-" + i.toString().padStart(2, '0') + ".jpg"
            namaTertulis.add(namaBerkas)
            FileOutputStream(File(dir, namaBerkas)).use { out ->
                page.bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            val arrBubbles = JSONArray()
            page.bubbles.forEach { arrBubbles.put(bubbleKeJson(it)) }
            val arrStrokes = JSONArray()
            page.eraserStrokes.forEach { s ->
                val titik = JSONArray()
                s.points.forEach { p ->
                    titik.put(p.first.toDouble())
                    titik.put(p.second.toDouble())
                }
                arrStrokes.put(JSONObject().apply {
                    put("titik", titik)
                    put("ukuran", s.size.toDouble())
                    put("warna", s.colorInt)
                })
            }
            arrHalaman.put(JSONObject().apply {
                put("nama", page.name)
                put("berkas", namaBerkas)
                put("bubbles", arrBubbles)
                put("strokes", arrStrokes)
            })
        }
        // Berkas halaman sisa dari simpanan lama yang jumlah halamannya
        // lebih banyak harus dibuang, supaya isi folder persis pekerjaan ini.
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("hal-") && f.name.endsWith(".jpg") && f.name !in namaTertulis) {
                f.delete()
            }
        }
        val meta = JSONObject().apply {
            put("nama", nama)
            put("dibuat", dibuat)
            put("halamanIni", halamanIni)
            put("gayaUmum", styleKeJson(gayaUmum))
            put("halaman", arrHalaman)
            put("sidik", sidikPakai)
        }
        File(dir, "meta.json").writeText(meta.toString())
        return InfoPekerjaan(id, nama, dibuat, pages.size, sidikPakai)
    }

    fun muat(context: Context, id: String): HasilMuat {
        val dir = File(folderInduk(context), id)
        val meta = JSONObject(File(dir, "meta.json").readText())
        val arr = meta.getJSONArray("halaman")
        val pages = mutableListOf<ComicPage>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val bmp = BitmapFactory.decodeFile(File(dir, o.getString("berkas")).absolutePath)
                ?: throw IllegalStateException("Gambar halaman ${i + 1} rusak.")
            val bubbles = mutableListOf<DialogBubble>()
            val ab = o.optJSONArray("bubbles") ?: JSONArray()
            for (j in 0 until ab.length()) bubbles.add(jsonKeBubble(ab.getJSONObject(j)))
            val strokes = mutableListOf<BrushStroke>()
            val asr = o.optJSONArray("strokes") ?: JSONArray()
            for (j in 0 until asr.length()) {
                val so = asr.getJSONObject(j)
                val titik = so.getJSONArray("titik")
                val pts = mutableListOf<Pair<Float, Float>>()
                var k = 0
                while (k + 1 < titik.length()) {
                    pts.add(titik.getDouble(k).toFloat() to titik.getDouble(k + 1).toFloat())
                    k += 2
                }
                strokes.add(BrushStroke(pts, so.optDouble("ukuran", 30.0).toFloat(), so.optInt("warna", 0)))
            }
            pages.add(ComicPage(o.optString("nama", "halaman-${i + 1}"), bmp, bubbles, strokes))
        }
        val idx = meta.optInt("halamanIni", 0).coerceIn(0, maxOf(0, pages.size - 1))
        return HasilMuat(pages, idx, jsonKeStyle(meta.optJSONObject("gayaUmum")), meta.optString("sidik", ""))
    }

    fun hapus(context: Context, id: String) {
        File(folderInduk(context), id).deleteRecursively()
    }
}
