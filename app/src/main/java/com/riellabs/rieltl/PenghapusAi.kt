package com.riellabs.rieltl

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Penghapus AI: menghapus teks asli yang menempel di gambar (tulisan tangan,
 * teks miring, tulisan di benda) memakai model LaMa yang berjalan langsung
 * di HP. Model TIDAK ditanam di APK; pengguna mengunduhnya sekali dari
 * dalam aplikasi (pilihan Ringan / Besar), sesudah itu jalan tanpa internet.
 * Tanpa model pun aplikasi bekerja persis seperti biasa.
 */
object PenghapusAi {
    private const val BASIS_URL = "https://model-penghapus.pages.dev"

    data class InfoModel(
        val kunci: String,
        val nama: String,
        val keterangan: String,
        val ukuran: Long,
        val sha256: String,
        val potongan: List<String>,
        val berkas: String
    )

    val RINGAN = InfoModel(
        kunci = "ringan",
        nama = "Ringan",
        keterangan = "±37 MB · Cepat · Cukup untuk kebanyakan halaman.",
        ukuran = 36931151L,
        sha256 = "4e3b78a253eb4abf21896811c928ffa91214b916e5d6ced24cecdd7999b4aaa1",
        potongan = listOf("ringan-00", "ringan-01"),
        berkas = "penghapus-ringan.onnx"
    )

    val BESAR = InfoModel(
        kunci = "besar",
        nama = "Besar",
        keterangan = "±208 MB · Lebih lambat · Paling bersih untuk gambar ramai di belakang teks.",
        ukuran = 208044816L,
        sha256 = "1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6",
        potongan = (0..9).map { "besar-%02d".format(it) },
        berkas = "penghapus-besar.onnx"
    )

    val SEMUA = listOf(RINGAN, BESAR)

    fun info(kunci: String): InfoModel = if (kunci == "besar") BESAR else RINGAN

    private fun folderModel(context: Context): File =
        File(context.filesDir, "model-penghapus").apply { mkdirs() }

    fun berkasModel(context: Context, kunci: String): File =
        File(folderModel(context), info(kunci).berkas)

    fun terpasang(context: Context, kunci: String): Boolean {
        val f = berkasModel(context, kunci)
        return f.exists() && f.length() == info(kunci).ukuran
    }

    fun hapusModel(context: Context, kunci: String) {
        val f = berkasModel(context, kunci)
        synchronized(PenghapusAi::class.java) {
            sesiCache?.let {
                if (it.first == f.absolutePath) {
                    try { it.second.close() } catch (_: Exception) {}
                    sesiCache = null
                }
            }
        }
        f.delete()
    }

    private val klien = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    /** Mengunduh model potongan demi potongan, memeriksa keutuhannya (SHA-256). */
    suspend fun unduh(context: Context, kunci: String, progres: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val info = info(kunci)
            val target = berkasModel(context, kunci)
            val sementara = File(folderModel(context), info.berkas + ".unduh")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            FileOutputStream(sementara).use { out ->
                for (nama in info.potongan) {
                    val req = Request.Builder().url("$BASIS_URL/$nama").build()
                    klien.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) {
                            sementara.delete()
                            throw IllegalStateException("Gagal mengunduh model (${res.code}). Periksa internet lalu coba lagi.")
                        }
                        val body = res.body ?: throw IllegalStateException("Unduhan model kosong.")
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                total += n
                                progres((total.toFloat() / info.ukuran.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (total != info.ukuran || !hex.equals(info.sha256, ignoreCase = true)) {
                sementara.delete()
                throw IllegalStateException("Berkas model tidak utuh. Silakan unduh ulang.")
            }
            if (target.exists()) target.delete()
            sementara.renameTo(target)
            target
        }

    private var sesiCache: Pair<String, OrtSession>? = null

    private fun sesiUntuk(berkas: File): OrtSession {
        synchronized(PenghapusAi::class.java) {
            sesiCache?.let { if (it.first == berkas.absolutePath) return it.second }
            sesiCache?.second?.let { try { it.close() } catch (_: Exception) {} }
            val env = OrtEnvironment.getEnvironment()
            val sesi = env.createSession(berkas.absolutePath, OrtSession.SessionOptions())
            sesiCache = berkas.absolutePath to sesi
            return sesi
        }
    }

    /**
     * Menghapus teks asli di dalam kotak (x, y, w, h — piksel bitmap halaman).
     * Mengembalikan bitmap halaman BARU; bitmap asal tidak diubah.
     * Cara kerja: potong daerah sekitar teks, buat topeng dari piksel huruf,
     * model menggambar ulang daerah bertopeng, tempel balik hanya daerah itu.
     */
    fun hapusTeks(bitmap: Bitmap, x: Float, y: Float, w: Float, h: Float, berkas: File): Bitmap {
        val bw = bitmap.width
        val bh = bitmap.height
        val tepi = max(28f, max(w, h) * 0.45f)
        val cx0 = max(0f, x - tepi).roundToInt()
        val cy0 = max(0f, y - tepi).roundToInt()
        val cx1 = min(bw.toFloat(), x + w + tepi).roundToInt()
        val cy1 = min(bh.toFloat(), y + h + tepi).roundToInt()
        val cw = cx1 - cx0
        val ch = cy1 - cy0
        require(cw > 8 && ch > 8) { "Daerah teks terlalu kecil." }
        val potongan = Bitmap.createBitmap(bitmap, cx0, cy0, cw, ch)

        val kx = (x - cx0).roundToInt().coerceIn(0, cw - 1)
        val ky = (y - cy0).roundToInt().coerceIn(0, ch - 1)
        val kw = w.roundToInt().coerceAtMost(cw - kx).coerceAtLeast(1)
        val kh = h.roundToInt().coerceAtMost(ch - ky).coerceAtLeast(1)

        val piksel = IntArray(cw * ch)
        potongan.getPixels(piksel, 0, cw, 0, 0, cw, ch)

        // topeng huruf: teks gelap di latar terang, atau teks terang di latar gelap
        var gelap = 0
        var jumlahLum = 0L
        for (j in 0 until kh) {
            for (i in 0 until kw) {
                val p = piksel[(ky + j) * cw + (kx + i)]
                val lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                jumlahLum += lum
                if (lum < 205) gelap++
            }
        }
        val rataLum = jumlahLum / (kw * kh).toLong()
        val hurufTerang = gelap < (kw * kh) * 0.02 && rataLum < 110
        var topeng = ByteArray(cw * ch)
        for (j in 0 until kh) {
            for (i in 0 until kw) {
                val p = piksel[(ky + j) * cw + (kx + i)]
                val lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                val kena = if (hurufTerang) lum > 150 else lum < 205
                if (kena) topeng[(ky + j) * cw + (kx + i)] = 1
            }
        }
        // Pilah bentuk huruf saja: buang gumpalan yang terlalu kecil (titik
        // pola/bintik) dan yang terlalu besar (gambar latar yang menyatu),
        // supaya yang terhapus hanya hurufnya — gambar di luar huruf tidak
        // disentuh sama sekali. Bila pilahan kosong (mis. satu huruf
        // raksasa memenuhi kotak), topeng awal dipakai lagi apa adanya.
        run {
            val luasKotak = kw * kh
            val skalaHalaman = bw / 900f
            val minLuas = max(12, (25 * skalaHalaman * skalaHalaman).roundToInt())
            val maksLuas = (luasKotak * 0.45).toInt()
            val label = IntArray(cw * ch) { -1 }
            val hasil = ByteArray(cw * ch)
            var nomor = 0
            var terpakai = 0
            val tumpukan = ArrayDeque<Int>()
            val anggota = ArrayList<Int>()
            for (s in topeng.indices) {
                if (topeng[s].toInt() == 0 || label[s] >= 0) continue
                anggota.clear()
                tumpukan.clear()
                tumpukan.addLast(s)
                label[s] = nomor
                while (!tumpukan.isEmpty()) {
                    val p = tumpukan.removeLast()
                    anggota.add(p)
                    val px2 = p % cw
                    val py2 = p / cw
                    for (dj in -1..1) {
                        for (di in -1..1) {
                            if (dj == 0 && di == 0) continue
                            val jj = py2 + dj
                            val ii = px2 + di
                            if (jj in 0 until ch && ii in 0 until cw) {
                                val q = jj * cw + ii
                                if (topeng[q].toInt() == 1 && label[q] < 0) {
                                    label[q] = nomor
                                    tumpukan.addLast(q)
                                }
                            }
                        }
                    }
                }
                if (anggota.size in minLuas..maksLuas) {
                    for (p in anggota) hasil[p] = 1
                    terpakai += anggota.size
                }
                nomor++
            }
            if (terpakai >= luasKotak * 0.01) topeng = hasil
        }
        // lebarkan topeng 2 kali agar pinggir huruf ikut terhapus
        repeat(2) {
            val baru = topeng.copyOf()
            for (j in 0 until ch) {
                for (i in 0 until cw) {
                    if (topeng[j * cw + i].toInt() == 1) continue
                    var kena = false
                    for (dj in -1..1) {
                        for (di in -1..1) {
                            val jj = j + dj
                            val ii = i + di
                            if (jj in 0 until ch && ii in 0 until cw && topeng[jj * cw + ii].toInt() == 1) {
                                kena = true
                                break
                            }
                        }
                        if (kena) break
                    }
                    if (kena) baru[j * cw + i] = 1
                }
            }
            topeng = baru
        }

        // masukan model: gambar + topeng, keduanya 512x512
        val skala = Bitmap.createScaledBitmap(potongan, 512, 512, true)
        val piksel512 = IntArray(512 * 512)
        skala.getPixels(piksel512, 0, 512, 0, 0, 512, 512)
        val luas = 512 * 512
        val dataGambar = FloatArray(3 * luas)
        for (i in piksel512.indices) {
            val p = piksel512[i]
            dataGambar[i] = Color.red(p) / 255f
            dataGambar[luas + i] = Color.green(p) / 255f
            dataGambar[2 * luas + i] = Color.blue(p) / 255f
        }
        val topengBmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val pikselTopeng = IntArray(cw * ch)
        for (i in topeng.indices) {
            pikselTopeng[i] = if (topeng[i].toInt() == 1) Color.WHITE else Color.BLACK
        }
        topengBmp.setPixels(pikselTopeng, 0, cw, 0, 0, cw, ch)
        val topeng512Bmp = Bitmap.createScaledBitmap(topengBmp, 512, 512, false)
        val pikselTopeng512 = IntArray(luas)
        topeng512Bmp.getPixels(pikselTopeng512, 0, 512, 0, 0, 512, 512)
        val dataTopeng = FloatArray(luas)
        for (i in pikselTopeng512.indices) {
            dataTopeng[i] = if (Color.red(pikselTopeng512[i]) > 127) 1f else 0f
        }

        val env = OrtEnvironment.getEnvironment()
        val sesi = sesiUntuk(berkas)
        val tensorGambar = OnnxTensor.createTensor(env, FloatBuffer.wrap(dataGambar), longArrayOf(1, 3, 512, 512))
        val tensorTopeng = OnnxTensor.createTensor(env, FloatBuffer.wrap(dataTopeng), longArrayOf(1, 1, 512, 512))
        val keluaranMentah: Array<Array<Array<FloatArray>>>
        sesi.run(mapOf("image" to tensorGambar, "mask" to tensorTopeng)).use { hasil ->
            @Suppress("UNCHECKED_CAST")
            keluaranMentah = hasil[0].value as Array<Array<Array<FloatArray>>>
        }
        tensorGambar.close()
        tensorTopeng.close()

        val pikselHasil = IntArray(luas)
        for (i in pikselHasil.indices) {
            val yy = i / 512
            val xx = i % 512
            val r = keluaranMentah[0][0][yy][xx].roundToInt().coerceIn(0, 255)
            val g = keluaranMentah[0][1][yy][xx].roundToInt().coerceIn(0, 255)
            val b = keluaranMentah[0][2][yy][xx].roundToInt().coerceIn(0, 255)
            pikselHasil[i] = Color.rgb(r, g, b)
        }
        val hasil512 = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        hasil512.setPixels(pikselHasil, 0, 512, 0, 0, 512, 512)
        val hasilCrop = Bitmap.createScaledBitmap(hasil512, cw, ch, true)
        val pikselHasilCrop = IntArray(cw * ch)
        hasilCrop.getPixels(pikselHasilCrop, 0, cw, 0, 0, cw, ch)

        // tempel balik hanya daerah bertopeng, pinggirnya diperhalus
        val alfa = FloatArray(cw * ch)
        for (i in topeng.indices) alfa[i] = if (topeng[i].toInt() == 1) 1f else 0f
        val alfaHalus = FloatArray(cw * ch)
        for (j in 0 until ch) {
            for (i in 0 until cw) {
                var s = 0f
                var n = 0
                for (dj in -1..1) {
                    for (di in -1..1) {
                        val jj = j + dj
                        val ii = i + di
                        if (jj in 0 until ch && ii in 0 until cw) {
                            s += alfa[jj * cw + ii]
                            n++
                        }
                    }
                }
                alfaHalus[j * cw + i] = s / n
            }
        }
        val pikselAkhir = IntArray(cw * ch)
        for (i in piksel.indices) {
            val a = alfaHalus[i]
            if (a <= 0f) {
                pikselAkhir[i] = piksel[i]
                continue
            }
            val po = piksel[i]
            val ph = pikselHasilCrop[i]
            val r = (Color.red(po) * (1 - a) + Color.red(ph) * a).roundToInt()
            val g = (Color.green(po) * (1 - a) + Color.green(ph) * a).roundToInt()
            val b = (Color.blue(po) * (1 - a) + Color.blue(ph) * a).roundToInt()
            pikselAkhir[i] = Color.rgb(r, g, b)
        }
        val potonganBaru = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        potonganBaru.setPixels(pikselAkhir, 0, cw, 0, 0, cw, ch)

        val halamanBaru = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(halamanBaru).drawBitmap(potonganBaru, cx0.toFloat(), cy0.toFloat(), null)
        return halamanBaru
    }
}
