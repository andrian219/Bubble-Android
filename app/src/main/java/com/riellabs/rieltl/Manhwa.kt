package com.riellabs.rieltl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Mode manhwa: potongan strip berurutan digabung vertikal jadi lembar
// lebar maks 900px tinggi maks 3000px, satu permintaan AI per lembar,
// lalu box_2d dipetakan balik ke potongan asalnya. Sama seperti web.
// Mode manga tidak menyentuh berkas ini sama sekali.

data class SegmenLembar(
    val idx: Int,
    val srcY: Int,
    val srcH: Int,
    val destY: Int,
    val destH: Int
)

data class LembarManhwa(
    val lebar: Int,
    val tinggi: Int,
    val items: List<SegmenLembar>
)

// Kotak mentah hasil AI terhadap lembar (box_2d 0-1000), belum dipetakan.
data class KotakMentah(
    val ymin: Float,
    val xmin: Float,
    val ymax: Float,
    val xmax: Float,
    val original: String,
    val translated: String,
    val bgColorHex: String,
    val textColorHex: String,
    val jenis: String
)

// Kelompokkan indeks berurutan jadi lembar gabungan. Potongan yang lebih
// tinggi dari batas lembar dipotong jadi segmen (srcY..srcY+srcH).
// ukuran: peta indeks halaman -> (lebar, tinggi) bitmap asalnya.
fun buatLembar(indeks: List<Int>, ukuran: Map<Int, Pair<Int, Int>>): List<LembarManhwa> {
    val urut = indeks.sorted()
    if (urut.isEmpty()) return emptyList()
    val lebarUrut = urut.map { ukuran.getValue(it).first }.sorted()
    val median = lebarUrut[lebarUrut.size / 2]
    val w = max(320, min(900, median))
    val maksTinggi = 3000
    val lembar = mutableListOf<MutableList<SegmenLembar>>()
    var tinggiKini = 0
    fun mulaiBaru() {
        lembar.add(mutableListOf())
        tinggiKini = 0
    }
    for (i in urut) {
        val (imgW, imgH) = ukuran.getValue(i)
        val skala = w.toFloat() / imgW.toFloat()
        var srcY = 0
        while (srcY < imgH) {
            if (lembar.isEmpty() || tinggiKini >= maksTinggi) mulaiBaru()
            val ruang = maksTinggi - tinggiKini
            val srcH = min(imgH - srcY, max(1, floor(ruang / skala).toInt()))
            val destH = max(1, (srcH * skala).roundToInt())
            lembar.last().add(SegmenLembar(i, srcY, srcH, tinggiKini, destH))
            tinggiKini += destH
            srcY += srcH
            if (srcY < imgH) mulaiBaru()
        }
    }
    return lembar.filter { it.isNotEmpty() }.map { items ->
        LembarManhwa(w, items.sumOf { it.destH }, items)
    }
}

// Hanya indeks berurutan yang digabung; celah memulai kelompok baru.
fun kelompokBerurutan(indeks: List<Int>): List<List<Int>> {
    val kelompok = mutableListOf<MutableList<Int>>()
    for (i in indeks.sorted()) {
        val terakhir = kelompok.lastOrNull()
        if (terakhir != null && i == terakhir.last() + 1) terakhir.add(i)
        else kelompok.add(mutableListOf(i))
    }
    return kelompok
}

fun gambarLembar(pages: List<ComicPage>, lembar: LembarManhwa): Bitmap {
    val bmp = Bitmap.createBitmap(lembar.lebar, lembar.tinggi, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)
    val cat = Paint(Paint.FILTER_BITMAP_FLAG)
    for (it in lembar.items) {
        val img = pages[it.idx].bitmap
        canvas.drawBitmap(
            img,
            Rect(0, it.srcY, img.width, it.srcY + it.srcH),
            RectF(0f, it.destY.toFloat(), lembar.lebar.toFloat(), (it.destY + it.destH).toFloat()),
            cat
        )
    }
    return bmp
}

// Petakan box_2d (0-1000 terhadap lembar) balik ke potongan asalnya.
// Kotak rusak (bukan angka, terbalik/kosong) dan kotak yang pusatnya di
// luar lembar dibuang. Hasil memuat daftar (mungkin kosong) untuk setiap
// potongan di lembar, supaya pemanggil tahu potongan mana yang dibersihkan.
fun petakanHasilLembar(
    lembar: LembarManhwa,
    parsed: List<KotakMentah>,
    ukuran: Map<Int, Pair<Int, Int>>
): Map<Int, List<DialogBubble>> {
    val perHalaman = LinkedHashMap<Int, MutableList<DialogBubble>>()
    for (it in lembar.items) perHalaman.getOrPut(it.idx) { mutableListOf() }
    for (b in parsed) {
        if (!b.ymin.isFinite() || !b.xmin.isFinite() || !b.ymax.isFinite() || !b.xmax.isFinite()) continue
        if (b.xmax <= b.xmin || b.ymax <= b.ymin) continue
        val xTengah = (b.xmin + b.xmax) / 2f
        val yTengah = (b.ymin + b.ymax) / 2f / 1000f * lembar.tinggi
        if (xTengah < 0f || xTengah > 1000f || yTengah < 0f || yTengah >= lembar.tinggi) continue
        val it = lembar.items.firstOrNull { yTengah >= it.destY && yTengah < it.destY + it.destH }
            ?: continue
        val (imgW, imgH) = ukuran.getValue(it.idx)
        val skalaX = imgW.toFloat() / lembar.lebar.toFloat()
        val skalaY = it.srcH.toFloat() / it.destH.toFloat()
        val x = b.xmin / 1000f * lembar.lebar * skalaX
        val y = it.srcY + (b.ymin / 1000f * lembar.tinggi - it.destY) * skalaY
        val w = (b.xmax - b.xmin) / 1000f * lembar.lebar * skalaX
        val h = (b.ymax - b.ymin) / 1000f * lembar.tinggi * skalaY
        if (y + h < 0f || y > imgH) continue
        perHalaman.getValue(it.idx).add(
            DialogBubble(
                x = x.coerceIn(0f, max(0f, imgW - 1f)),
                y = y.coerceIn(0f, max(0f, imgH - 1f)),
                w = w.coerceIn(8f, max(8f, imgW.toFloat())),
                h = h.coerceIn(8f, max(8f, imgH.toFloat())),
                original = b.original,
                translated = b.translated,
                bgColorHex = b.bgColorHex,
                textColorHex = b.textColorHex,
                jenis = b.jenis
            )
        )
    }
    return perHalaman
}
