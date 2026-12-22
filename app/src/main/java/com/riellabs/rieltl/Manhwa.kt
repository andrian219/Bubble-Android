package com.riellabs.rieltl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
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
    // Strip kontinu dalam skala lembar; jendela 3000px bergeser 2500px
    // (tumpang-tindih 500px) supaya kotak narasi/dialog yang terpotong di
    // batas satu lembar tampil utuh di lembar tetangganya. Duplikat zona
    // tumpang-tindih disaring gabungDialog saat hasil digabungkan.
    val awal = FloatArray(urut.size)
    var total = 0f
    for (k in urut.indices) {
        val (imgW, imgH) = ukuran.getValue(urut[k])
        awal[k] = total
        total += imgH.toFloat() * w.toFloat() / imgW.toFloat()
    }
    val hasil = mutableListOf<LembarManhwa>()
    var mulai = 0f
    while (mulai < total) {
        val akhir = min(mulai + 3000f, total)
        val items = mutableListOf<SegmenLembar>()
        for (k in urut.indices) {
            val i = urut[k]
            val (imgW, imgH) = ukuran.getValue(i)
            val skala = w.toFloat() / imgW.toFloat()
            val lo = max(awal[k], mulai)
            val hi = min(awal[k] + imgH * skala, akhir)
            if (hi <= lo) continue
            val destY = (lo - mulai).roundToInt()
            val destH = (hi - mulai).roundToInt() - destY
            if (destH < 1) continue
            val srcY = floor((lo - awal[k]) / skala).toInt().coerceIn(0, imgH - 1)
            val srcEnd = ceil((hi - awal[k]) / skala).toInt().coerceIn(srcY + 1, imgH)
            items.add(SegmenLembar(i, srcY, srcEnd - srcY, destY, destH))
        }
        if (items.isNotEmpty()) {
            hasil.add(LembarManhwa(w, max(1, (akhir - mulai).roundToInt()), items))
        }
        if (akhir >= total) break
        mulai += 2500f
    }
    return hasil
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

// Manga multi-halaman satu kirim: halaman tercentang ditumpuk vertikal
// jadi satu gambar dipisah pita gelap 24px, lalu dipetakan balik per
// halaman dengan petakanHasilLembar yang sama seperti manhwa. Lebar
// menyusut bila tumpukan sangat tinggi supaya bitmap kiriman tidak
// raksasa di HP 4GB (peringatan huruf kecil tampil di pemilih).
fun buatTumpukanManga(indeks: List<Int>, ukuran: Map<Int, Pair<Int, Int>>): LembarManhwa {
    val urut = indeks.sorted()
    if (urut.isEmpty()) return LembarManhwa(320, 1, emptyList())
    val lebarUrut = urut.map { ukuran.getValue(it).first }.sorted()
    var w = max(320, min(900, lebarUrut[lebarUrut.size / 2]))
    fun totalTinggi(lebar: Int): Int {
        var t = 24 * max(0, urut.size - 1)
        for (i in urut) {
            val (iw, ih) = ukuran.getValue(i)
            t += max(1, (ih.toFloat() * lebar / iw).roundToInt())
        }
        return t
    }
    val totalAwal = totalTinggi(w)
    if (totalAwal > 10000) w = max(240, (w.toFloat() * 10000f / totalAwal).roundToInt())
    val items = mutableListOf<SegmenLembar>()
    var y = 0
    for (i in urut) {
        val (iw, ih) = ukuran.getValue(i)
        val destH = max(1, (ih.toFloat() * w / iw).roundToInt())
        items.add(SegmenLembar(i, 0, ih, y, destH))
        y += destH + 24
    }
    return LembarManhwa(w, max(1, y - 24), items)
}

fun gambarLembar(pages: List<ComicPage>, lembar: LembarManhwa, latar: Int = Color.WHITE): Bitmap {
    val bmp = Bitmap.createBitmap(lembar.lebar, lembar.tinggi, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(latar)  // putih manhwa; gelap = pita pemisah tumpukan manga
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

// Gabungkan dialog hasil lembar baru ke yang sudah ada. Kotak di zona
// tumpang-tindih antarlembar muncul dua kali (satu mungkin terpotong di
// tepi lembar): yang dianggap sama disisakan satu, luasnya yang besar.
fun gabungDialog(lama: List<DialogBubble>, baru: List<DialogBubble>): List<DialogBubble> {
    val hasil = lama.toMutableList()
    for (b in baru) {
        val k = hasil.indexOfFirst { samaDialog(it, b) }
        if (k < 0) hasil.add(b)
        else if (b.w * b.h > hasil[k].w * hasil[k].h) hasil[k] = b
    }
    return hasil
}

private fun samaDialog(a: DialogBubble, b: DialogBubble): Boolean {
    val irisanW = min(a.x + a.w, b.x + b.w) - max(a.x, b.x)
    val irisanH = min(a.y + a.h, b.y + b.h) - max(a.y, b.y)
    if (irisanW <= 0f || irisanH <= 0f) return false
    val luasKecil = min(a.w * a.h, b.w * b.h)
    if (luasKecil <= 0f || irisanW * irisanH / luasKecil <= 0.5f) return false
    return teksMirip(a.original, b.original) || teksMirip(a.translated, b.translated)
}

private fun teksMirip(a: String, b: String): Boolean {
    fun normal(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    val na = normal(a)
    val nb = normal(b)
    if (na.isEmpty() || nb.isEmpty()) return na == nb
    if (na == nb || na.contains(nb) || nb.contains(na)) return true
    val kataA = na.split(' ').toSet()
    val kataB = nb.split(' ').toSet()
    return kataA.intersect(kataB).size.toFloat() / min(kataA.size, kataB.size) > 0.6f
}
