package com.riellabs.rieltl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BgPaper = Color(0xFFF6F1E7)
private val PanelPaper = Color(0xFFFFFDF8)
private val BorderSand = Color(0xFFE3DCCB)
private val InkDark = Color(0xFF1F2430)
private val MutedText = Color(0xFF6B7280)
private val AccentRed = Color(0xFFBC3B2A) // merah pena, aksen utama Bubble
private val AccentRedDark = Color(0xFF9E2E20)
private val DangerRed = Color(0xFFBC3B2A)
private val TintRed = Color(0xFFF9E8E4) // cuci emas muda (dulu cuci merah)
private val OkGreen = Color(0xFF175C3A)
private val CanvasBg = Color(0xFFEAE6DB)

private val FontPjs = FontFamily(
    Font(R.font.pjs_regular, FontWeight.Normal),
    Font(R.font.pjs_semibold, FontWeight.SemiBold),
    Font(R.font.pjs_bold, FontWeight.Bold),
    Font(R.font.pjs_extrabold, FontWeight.ExtraBold)
)
private val FontFraunces = FontFamily(
    Font(R.font.fraunces_semibold, FontWeight.SemiBold),
    Font(R.font.fraunces_bold, FontWeight.Bold)
)

private fun pjsTypography(): Typography {
    val b = Typography()
    return Typography(
        displayLarge = b.displayLarge.copy(fontFamily = FontPjs),
        displayMedium = b.displayMedium.copy(fontFamily = FontPjs),
        displaySmall = b.displaySmall.copy(fontFamily = FontPjs),
        headlineLarge = b.headlineLarge.copy(fontFamily = FontPjs),
        headlineMedium = b.headlineMedium.copy(fontFamily = FontPjs),
        headlineSmall = b.headlineSmall.copy(fontFamily = FontPjs),
        titleLarge = b.titleLarge.copy(fontFamily = FontPjs),
        titleMedium = b.titleMedium.copy(fontFamily = FontPjs),
        titleSmall = b.titleSmall.copy(fontFamily = FontPjs),
        bodyLarge = b.bodyLarge.copy(fontFamily = FontPjs),
        bodyMedium = b.bodyMedium.copy(fontFamily = FontPjs),
        bodySmall = b.bodySmall.copy(fontFamily = FontPjs),
        labelLarge = b.labelLarge.copy(fontFamily = FontPjs),
        labelMedium = b.labelMedium.copy(fontFamily = FontPjs),
        labelSmall = b.labelSmall.copy(fontFamily = FontPjs)
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = AccentRed,
                    background = BgPaper,
                    surface = PanelPaper,
                    onSurface = InkDark,
                    primaryContainer = TintRed,
                    onPrimaryContainer = InkDark,
                    outline = BorderSand,
                    onSurfaceVariant = MutedText,
                    error = AccentRedDark
                ),
                typography = pjsTypography()
            ) {
                RielTlApp(prefs)
            }
        }
    }
}

@Composable
fun RielTlApp(prefs: android.content.SharedPreferences) {
    var token by remember { mutableStateOf(prefs.getString("bubble_token", "").orEmpty()) }
    var userEmail by remember { mutableStateOf("") }

    LaunchedEffect(token) {
        if (token.isNotEmpty()) {
            try {
                userEmail = RielApi.verifyToken(token)
            } catch (_: Exception) {
                token = ""
                prefs.edit().remove("bubble_token").apply()
            }
        }
    }

    if (token.isEmpty()) {
        AuthScreen(
            onAuthenticated = { newToken, email ->
                token = newToken
                userEmail = email
                prefs.edit().putString("bubble_token", newToken).apply()
            }
        )
    } else {
        EditorScreen(
            token = token,
            userEmail = userEmail,
            onLogout = {
                token = ""
                userEmail = ""
                prefs.edit().remove("bubble_token").apply()
            }
        )
    }
}

@Composable
fun AuthScreen(onAuthenticated: (String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var emailInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var passVisible by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPaper)
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_bubble),
                contentDescription = "Logo Bubble",
                modifier = Modifier.size(92.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text("Bubble", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = InkDark, fontFamily = FontFraunces)
            Text("Penerjemah manga pribadimu", fontSize = 13.sp, color = MutedText)
            Spacer(Modifier.height(24.dp))

            Card(
                colors = CardDefaults.cardColors(containerColor = PanelPaper),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSand, RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Email", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkDark)
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        placeholder = { Text("nama@email.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Kata sandi", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkDark)
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it },
                        placeholder = { Text("Kata sandi (min. 6 karakter)") },
                        visualTransformation = if (passVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passVisible = !passVisible }) {
                                Icon(
                                    imageVector = if (passVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passVisible) "Sembunyikan kata sandi" else "Tampilkan kata sandi"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorMsg != null) {
                        Text(errorMsg!!, color = AccentRedDark, fontSize = 12.sp)
                    }

                    Button(
                        enabled = !loading,
                        onClick = {
                            if (emailInput.trim().isEmpty() || passInput.isEmpty()) {
                                errorMsg = "Isi email dan kata sandi dulu."
                                return@Button
                            }
                            scope.launch {
                                loading = true
                                errorMsg = null
                                try {
                                    val (tk, email) = RielApi.authEmail("/auth/login", emailInput, passInput, "")
                                    onAuthenticated(tk, email)
                                } catch (e: Exception) {
                                    errorMsg = e.message ?: "Gagal masuk."
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text(if (loading) "Memeriksa..." else "Masuk", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Belum punya akun?", fontSize = 13.sp, color = MutedText)
                        TextButton(onClick = {
                        if (emailInput.isBlank() || passInput.isBlank()) {
                            errorMsg = "Isi email dan kata sandi dulu."
                            return@TextButton
                        }
                        if (passInput.length < 6) {
                            errorMsg = "Kata sandi minimal 6 karakter."
                            return@TextButton
                        }
                        scope.launch {
                            loading = true
                            errorMsg = null
                            try {
                                val (tk, email) = RielApi.authEmail("/auth/register", emailInput, passInput, "")
                                onAuthenticated(tk, email)
                            } catch (e: Exception) {
                                errorMsg = e.message ?: "Gagal daftar."
                            } finally {
                                loading = false
                            }
                        }
                    }) {
                            Text("Daftar", fontWeight = FontWeight.Bold, color = AccentRed)
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(InkDark, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp, 2.dp)
                            .background(AccentRed)
                    )
                }
                Text("Riel Labs", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MutedText)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    token: String,
    userEmail: String,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pages by remember { mutableStateOf<List<ComicPage>>(emptyList()) }
    var currentIdx by remember { mutableStateOf(-1) }
    var selectedBubbleIdx by remember { mutableStateOf(-1) }
    var docName by remember { mutableStateOf("Bubble") }
    var statusText by remember { mutableStateOf("Siap. Unggah gambar atau PDF komik.") }
    var isBusy by remember { mutableStateOf(false) }

    var selectedLang by remember { mutableStateOf("auto") }
    var selectedModel by remember { mutableStateOf("auto") }

    var globalStyle by remember { mutableStateOf(BubbleStyle()) }
    var showGuides by remember { mutableStateOf(true) }
    var eraserMode by remember { mutableStateOf(false) }
    var brushSize by remember { mutableStateOf(30f) }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showQuickEditDialog by remember { mutableStateOf(false) }

    var showModelSheet by remember { mutableStateOf(false) }
    var modelAktif by remember { mutableStateOf<String?>(null) }
    var unduhKunci by remember { mutableStateOf<String?>(null) }
    var unduhProgres by remember { mutableStateOf(0f) }
    var sedangHapus by remember { mutableStateOf(false) }
    var modelNyala by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var tampilPopupMati by remember { mutableStateOf(false) }
    var kunciSendiri by remember { mutableStateOf<List<KunciSendiri>>(emptyList()) }
    var namaKunciBaru by remember { mutableStateOf("") }
    var nilaiKunciBaru by remember { mutableStateOf("") }
    var daftarKerja by remember { mutableStateOf<List<InfoPekerjaan>>(emptyList()) }
    var kerjaSibuk by remember { mutableStateOf(false) }
    var kerjaKonfirmasi by remember { mutableStateOf<InfoPekerjaan?>(null) }
    var massalJalan by remember { mutableStateOf(false) }
    var berhentiDiminta by remember { mutableStateOf(false) }
    var pilihTampil by remember { mutableStateOf(false) }
    var eksporMenunggu by remember { mutableStateOf<String?>(null) }
    var pilihanHalaman by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var idKerjaAktif by remember { mutableStateOf<String?>(null) }
    var sidikKerjaAktif by remember { mutableStateOf("") }
    // Format komik: pilihan terakhir diingat, ditanyakan sesudah unggah.
    var modeFormat by remember {
        mutableStateOf(
            if (context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
                    .getString("format_komik", "manga") == "manhwa"
            ) "manhwa" else "manga"
        )
    }
    var tampilPopupFormat by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val tersimpan = context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
            .getString("model_penghapus_aktif", null)
        modelAktif = when {
            tersimpan != null && PenghapusAi.terpasang(context, tersimpan) -> tersimpan
            PenghapusAi.terpasang(context, "ringan") -> "ringan"
            PenghapusAi.terpasang(context, "besar") -> "besar"
            else -> null
        }
        val prefsNyala = context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
        modelNyala = PenghapusAi.SEMUA.associate {
            it.kunci to prefsNyala.getBoolean("model_nyala_${it.kunci}", true)
        }
        try {
            val arrK = JSONArray(prefsNyala.getString("kunci_sendiri_json", "[]"))
            val tmpK = mutableListOf<KunciSendiri>()
            for (i in 0 until arrK.length()) {
                val o = arrK.getJSONObject(i)
                tmpK.add(KunciSendiri(o.optString("nama"), o.optString("kunci")))
            }
            kunciSendiri = tmpK
        } catch (e: Exception) {
        }
        daftarKerja = PenyimpanPekerjaan.daftar(context)
    }

    fun jalankanPenghapus() {
        val kunci = modelAktif
        if (kunci == null) {
            showModelSheet = true
            return
        }
        if (modelNyala[kunci] == false) {
            tampilPopupMati = true
            return
        }
        val idxHalaman = currentIdx
        val idxDialog = selectedBubbleIdx
        if (idxHalaman !in pages.indices || idxDialog !in pages[idxHalaman].bubbles.indices) {
            statusText = "Pilih dulu dialog atau teks bebas yang mau dihapus teks aslinya."
            return
        }
        scope.launch {
            sedangHapus = true
            statusText = "Menghapus teks asli dengan AI... (beberapa detik)"
            try {
                val halaman = pages[idxHalaman]
                val dialog = halaman.bubbles[idxDialog]
                val berkas = PenghapusAi.berkasModel(context, kunci)
                val bitmapBaru = withContext(Dispatchers.Default) {
                    PenghapusAi.hapusTeks(halaman.bitmap, dialog.x, dialog.y, dialog.w, dialog.h, berkas)
                }
                val bubblesBaru = halaman.bubbles.toMutableList().also {
                    it[idxDialog] = dialog.copy(sudahHapus = true)
                }
                pages = pages.toMutableList().also {
                    it[idxHalaman] = halaman.copy(bitmap = bitmapBaru, bubbles = bubblesBaru)
                }
                statusText = "Teks asli dialog #${idxDialog + 1} terhapus. Tinggal terjemahannya di gambar yang bersih."
            } catch (e: Exception) {
                statusText = "Penghapus AI gagal: ${e.message}"
                Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
            } finally {
                sedangHapus = false
            }
        }
    }


    fun simpanKunciSendiri(list: List<KunciSendiri>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("nama", it.nama).put("kunci", it.kunci)) }
        context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
            .edit().putString("kunci_sendiri_json", arr.toString()).apply()
    }

    // Jalur kunci yang sama untuk halaman manga dan lembar manhwa:
    // gaya dari server, kunci sendiri dicoba satu per satu.
    suspend fun <T> cobaKunci(panggil: suspend (KunciSendiri, String) -> T): Pair<T, String> {
        RielApi.muatGayaDariServer(token)
        if (kunciSendiri.isEmpty()) throw IllegalStateException("Bubble memakai kunci API milikmu. Tambahkan dulu di Pengaturan \u2192 Kunci API (maksimal 5 kunci).")
        var galatTerakhir: Exception? = null
        for (k in kunciSendiri) {
            val penyedia = RielApi.deteksiPenyedia(k.nama, k.kunci) ?: continue
            try {
                return panggil(k, penyedia) to "kunci sendiri \"${k.nama}\""
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                galatTerakhir = e
            }
        }
        throw IllegalStateException(galatTerakhir?.message ?: "Tidak ada kunci yang dikenal. Periksa nama dan jenis kuncimu.")
    }

    suspend fun terjemahkanSatu(target: ComicPage): Pair<List<DialogBubble>, String> =
        cobaKunci { k, penyedia ->
            RielApi.translatePageDirect(target, selectedLang, selectedModel, k.kunci, penyedia)
        }

    fun ukuranHalaman(): Map<Int, Pair<Int, Int>> =
        pages.mapIndexed { i, p -> i to (p.bitmap.width to p.bitmap.height) }.toMap()

    // Terjemahkan daftar lembar manhwa satu per satu ke mutable. Potongan
    // yang terbelah dua lembar tidak saling menghapus: lembar pertama
    // mengganti dialog potongan itu, lembar berikutnya menggabungkan.
    // Mengembalikan (lembar selesai, jalur kunci terakhir).
    suspend fun jalankanLembar(
        daftarLembar: List<LembarManhwa>,
        mutable: MutableList<ComicPage>,
        lapor: (Int, Int) -> Unit = { _, _ -> },
        berhenti: () -> Boolean = { false },
        manhwa: Boolean = true
    ): Pair<Int, String> {
        val ukuran = ukuranHalaman()
        val sudahBersih = mutableSetOf<Int>()
        var jalur = ""
        var nomor = 0
        for (lembar in daftarLembar) {
            if (berhenti()) break
            nomor++
            lapor(nomor, daftarLembar.size)
            val bmp = withContext(Dispatchers.Default) {
                gambarLembar(mutable, lembar, if (manhwa) android.graphics.Color.WHITE else 0xFF1F2430.toInt())
            }
            try {
                val (mentah, sumber) = cobaKunci { k, penyedia ->
                    RielApi.translateLembarDirect(bmp, selectedLang, selectedModel, k.kunci, penyedia, manhwa, if (manhwa) 0 else lembar.items.size)
                }
                jalur = sumber
                val perHalaman = petakanHasilLembar(lembar, mentah, ukuran)
                for ((idx, daftar) in perHalaman) {
                    val lama = if (idx in sudahBersih) mutable[idx].bubbles else emptyList()
                    mutable[idx] = mutable[idx].copy(bubbles = gabungDialog(lama, daftar))
                    sudahBersih.add(idx)
                }
                pages = mutable.toList()
            } finally {
                bmp.recycle()
            }
        }
        return nomor to jalur
    }


    fun jalankanEkspor(format: String, tingkat: String) {
        val kualitas = when (tingkat) { "maksimal" -> 95; "minimal" -> 70; else -> 90 }
        val skala = if (tingkat == "minimal") 0.6f else 1f
        val sibukPdf = format == "pdf"
        scope.launch {
            try {
                if (sibukPdf) {
                    isBusy = true
                    statusText = "Menyusun PDF (${pages.size} halaman)..."
                    withContext(Dispatchers.IO) {
                        MediaHelper.savePagesAsPdf(context, pages, globalStyle, docName, if (tingkat == "maksimal") 100 else kualitas, skala, manhwa = modeFormat == "manhwa")
                    }
                    statusText = "PDF tersimpan di Downloads/Bubble."
                } else {
                    val pg = pages[currentIdx]
                    withContext(Dispatchers.IO) {
                        var outBmp = Bitmap.createBitmap(pg.bitmap.width, pg.bitmap.height, Bitmap.Config.ARGB_8888)
                        renderPageToAndroidCanvas(Canvas(outBmp), context, pg, globalStyle, -1, false, manhwa = modeFormat == "manhwa")
                        if (skala != 1f) {
                            val kecil = Bitmap.createScaledBitmap(outBmp, (outBmp.width * skala).toInt().coerceAtLeast(1), (outBmp.height * skala).toInt().coerceAtLeast(1), true)
                            outBmp.recycle()
                            outBmp = kecil
                        }
                        val clean = pg.name.substringBeforeLast('.')
                        if (format == "png") {
                            MediaHelper.saveBitmapToDownloads(context, outBmp, "${clean}_Bubble.png", Bitmap.CompressFormat.PNG, 100)
                        } else {
                            MediaHelper.saveBitmapToDownloads(context, outBmp, "${clean}_Bubble.jpg", Bitmap.CompressFormat.JPEG, kualitas)
                        }
                        outBmp.recycle()
                    }
                    statusText = if (format == "png") "PNG tersimpan di Downloads/Bubble." else "JPG tersimpan di Downloads/Bubble."
                }
                Toast.makeText(context, statusText, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Gagal ekspor: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                if (sibukPdf) isBusy = false
            }
        }
    }

    fun muatKerja(info: InfoPekerjaan) {
        scope.launch {
            kerjaSibuk = true
            try {
                val hasil = withContext(Dispatchers.IO) { PenyimpanPekerjaan.muat(context, info.id) }
                pages = hasil.pages
                currentIdx = hasil.halamanIni
                globalStyle = hasil.gayaUmum
                idKerjaAktif = info.id
                sidikKerjaAktif = hasil.sidik.ifEmpty { info.sidik }
                selectedBubbleIdx = -1
                eraserMode = false
                showSettingsSheet = false
                statusText = "Pekerjaan dimuat: ${info.nama} (${hasil.pages.size} halaman)."
            } catch (e: Exception) {
                statusText = "Gagal memuat pekerjaan: ${e.message}"
            } finally {
                kerjaSibuk = false
            }
        }
    }

    fun idGabungan(): Set<String> = daftarKerja.map { it.id }.toSet()

    fun cariTargetSimpan(sidik: String): String? {
        val aktif = idKerjaAktif
        if (aktif != null && idGabungan().contains(aktif)) return aktif
        if (sidik.isNotEmpty()) {
            daftarKerja.firstOrNull { it.sidik.isNotEmpty() && it.sidik == sidik }?.let { return it.id }
        }
        return null
    }

    fun jalankanMassal(target: List<Int>) {
        scope.launch {
            isBusy = true
            massalJalan = true
            berhentiDiminta = false
            try {
                val mutable = pages.toMutableList()
                if (modeFormat == "manhwa") {
                    // Potongan tercentang dijahit logis per kelompok berurutan,
                    // lalu dipotong lembar 3000px tumpang-tindih 500px.
                    val semuaLembar = kelompokBerurutan(target).flatMap { buatLembar(it, ukuranHalaman()) }
                    val (lembarSelesai, jalur) = jalankanLembar(
                        semuaLembar,
                        mutable,
                        lapor = { n, total -> statusText = "Mode manhwa: lembar $n dari $total..." },
                        berhenti = { berhentiDiminta }
                    )
                    statusText = if (berhentiDiminta) {
                        "Dihentikan \u2014 $lembarSelesai dari ${semuaLembar.size} lembar manhwa selesai dan tersimpan."
                    } else {
                        "Semua ${target.size} potongan selesai dalam $lembarSelesai lembar manhwa \u2014 lewat $jalur."
                    }
                } else {
                    // Semua yang dicentang = satu gambar tumpukan = satu kali kirim.
                    statusText = "Mengirim ${target.size} halaman dalam satu kali kirim ke AI..."
                    try {
                        val tumpukan = buatTumpukanManga(target, ukuranHalaman())
                        val (_, jalur) = jalankanLembar(listOf(tumpukan), mutable, manhwa = false)
                        statusText = if (berhentiDiminta) {
                            "Berhenti diminta, tapi satu kali kirim yang sudah berjalan selesai dan hasilnya tersimpan (${target.size} halaman)."
                        } else {
                            "Selesai: ${target.size} halaman dalam 1 kali kirim \u2014 lewat $jalur."
                        }
                    } catch (e: SecurityException) {
                        throw e
                    } catch (e: Exception) {
                        statusText = "Gagal satu kali kirim: ${e.message}. Halaman tidak diubah."
                    }
                }
            } catch (e: SecurityException) {
                onLogout()
            } catch (e: Exception) {
                statusText = "Terhenti: ${e.message}"
            } finally {
                isBusy = false
                massalJalan = false
            }
        }
    }

    fun simpanKerjaSekarang() {
        if (pages.isEmpty()) {
            statusText = "Belum ada pekerjaan yang bisa disimpan."
            return
        }
        scope.launch {
            kerjaSibuk = true
            try {
                val nama = "Pekerjaan " + SimpleDateFormat("dd MMM HH:mm", Locale("id", "ID")).format(Date())
                val sidik = withContext(Dispatchers.IO) {
                    sidikKerjaAktif.ifEmpty { PenyimpanPekerjaan.hitungSidik(pages) }
                }
                val target = cariTargetSimpan(sidik)
                if (target == null && idGabungan().size >= 3) {
                    statusText = "Simpanan sudah penuh (maksimal 3 di HP). Hapus salah satu dulu."
                    return@launch
                }
                val info = withContext(Dispatchers.IO) {
                    PenyimpanPekerjaan.simpan(context, nama, pages, currentIdx, globalStyle, target, sidik)
                }
                idKerjaAktif = info.id
                sidikKerjaAktif = info.sidik
                daftarKerja = PenyimpanPekerjaan.daftar(context)
                statusText = if (target != null) {
                    "Pekerjaan diperbarui: ${info.nama} (${info.jumlahHalaman} halaman)."
                } else {
                    "Pekerjaan tersimpan: ${info.nama} (${info.jumlahHalaman} halaman)."
                }
            } catch (e: Exception) {
                statusText = "Gagal menyimpan pekerjaan: ${e.message}"
            } finally {
                kerjaSibuk = false
            }
        }
    }



    fun hapusKerja(info: InfoPekerjaan) {
        scope.launch {
            kerjaSibuk = true
            try {
                withContext(Dispatchers.IO) { PenyimpanPekerjaan.hapus(context, info.id) }
                daftarKerja = PenyimpanPekerjaan.daftar(context)
                statusText = "Simpanan dihapus: ${info.nama}."
            } catch (e: Exception) {
                statusText = "Gagal menghapus simpanan: ${e.message}"
            } finally {
                kerjaSibuk = false
            }
        }
    }








    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            statusText = "Memuat ${uris.size} berkas..."
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val all = mutableListOf<ComicPage>()
                    uris.forEachIndexed { i, uri ->
                        var name = "Halaman_${i + 1}.jpg"
                        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (cursor.moveToFirst() && idx >= 0) name = cursor.getString(idx)
                        }
                        if (i == 0) docName = name.substringBeforeLast('.').ifEmpty { "Bubble" }
                        all.addAll(MediaHelper.loadUriToPages(context, uri, name))
                    }
                    all
                }
                pages = loaded
                idKerjaAktif = null
                sidikKerjaAktif = ""
                currentIdx = if (loaded.isNotEmpty()) 0 else -1
                selectedBubbleIdx = -1
                statusText = "${loaded.size} halaman siap diterjemahkan."
                if (loaded.isNotEmpty()) tampilPopupFormat = true
            } catch (e: Exception) {
                statusText = "Gagal memuat: ${e.message}"
                Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
            } finally {
                isBusy = false
            }
        }
    }

    Scaffold(
        containerColor = BgPaper,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PanelPaper),
                title = {
                    Column {
                        Text("Bubble", fontWeight = FontWeight.Bold, fontSize = 19.sp, fontFamily = FontFraunces)
                        if (userEmail.isNotEmpty()) {
                            Text(userEmail, fontSize = 11.sp, color = MutedText)
                        }
                    }
                },
                actions = {
                    if (currentIdx >= 0 && pages.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = TintRed,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Text(
                                "${currentIdx + 1} / ${pages.size}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentRedDark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    IconButton(onClick = {
                        showSettingsSheet = true
                    }) {
                        Icon(Icons.Default.Tune, contentDescription = "Pengaturan & Dialog")
                    }
                    IconButton(onClick = onLogout) {
                        Icon(Icons.Default.Logout, contentDescription = "Keluar")
                    }
                }
            )
        }
    ) { innerPad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPad)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PanelPaper)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { filePicker.launch(arrayOf("image/*", "application/pdf")) }
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Unggah")
                    }

                    var langExpanded by remember { mutableStateOf(false) }
                    val langOptions = listOf(
                        "auto" to "Auto",
                        "Japanese" to "Jepang",
                        "Korean" to "Korea",
                        "English" to "Inggris"
                    )
                    Box {
                        OutlinedButton(onClick = { langExpanded = true }) {
                            Text(langOptions.first { it.first == selectedLang }.second)
                        }
                        DropdownMenu(expanded = langExpanded, onDismissRequest = { langExpanded = false }) {
                            langOptions.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = { selectedLang = value; langExpanded = false }
                                )
                            }
                        }
                    }

                    var modelExpanded by remember { mutableStateOf(false) }
                    val modelOptions = listOf(
                        "auto" to "Model: Auto",
                        "gemini-3-flash-preview" to "Gemini 3 Flash",
                        "gemini-3.8-flash" to "Gemini 3.8 Flash"
                    )
                    Box {
                        OutlinedButton(onClick = { modelExpanded = true }) {
                            Text(modelOptions.first { it.first == selectedModel }.second, maxLines = 1)
                        }
                        DropdownMenu(expanded = modelExpanded, onDismissRequest = { modelExpanded = false }) {
                            modelOptions.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = { selectedModel = value; modelExpanded = false }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        enabled = !isBusy && currentIdx >= 0,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                        onClick = {
                            scope.launch {
                                isBusy = true
                                statusText = "Menerjemahkan halaman ${currentIdx + 1}..."
                                try {
                                    if (modeFormat == "manhwa") {
                                        // Satu lembar mulai potongan aktif.
                                        val sisa = (currentIdx until pages.size).toList()
                                        val lembarPertama = buatLembar(sisa, ukuranHalaman()).first()
                                        val indeksLembar = lembarPertama.items.map { it.idx }.distinct()
                                        statusText = "Mode manhwa: menerjemahkan potongan ${indeksLembar.first() + 1}\u2013${indeksLembar.last() + 1} sebagai satu lembar..."
                                        val mutable = pages.toMutableList()
                                        val (_, jalur) = jalankanLembar(listOf(lembarPertama), mutable)
                                        selectedBubbleIdx = -1
                                        statusText = "Lembar manhwa selesai (${pages[currentIdx].bubbles.size} dialog di potongan ini) \u2014 lewat $jalur."
                                    } else {
                                        val target = pages[currentIdx]
                                        val (bubbles, sumberTl) = terjemahkanSatu(target)
                                        pages = pages.toMutableList().also {
                                            it[currentIdx] = target.copy(bubbles = bubbles)
                                        }
                                        selectedBubbleIdx = -1
                                        statusText = if (sumberTl == "server") "Selesai (${bubbles.size} dialog terdeteksi)." else "Selesai (${bubbles.size} dialog terdeteksi, lewat $sumberTl)."
                                    }
                                } catch (e: SecurityException) {
                                    onLogout()
                                } catch (e: Exception) {
                                    statusText = "Error: ${e.message}"
                                    Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
                                } finally {
                                    isBusy = false
                                }
                            }
                        }
                    ) {
                        Text("Terjemahkan", maxLines = 1, softWrap = false, fontSize = 13.sp)
                    }

                    if (pages.size > 1) {
                        Button(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            enabled = massalJalan || !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = if (massalJalan) DangerRed else InkDark),
                            onClick = {
                                if (massalJalan) {
                                    berhentiDiminta = true
                                    statusText = "Menghentikan sesudah panggilan yang sedang berjalan selesai..."
                                } else {
                                    pilihanHalaman = pages.indices.toSet()
                                    pilihTampil = true
                                }
                            }
                        ) {
                            Text(if (massalJalan) "Berhenti" else "Semua (${pages.size})", maxLines = 1, softWrap = false, fontSize = 13.sp)
                        }
                    }

                    var unduhMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            enabled = !isBusy && currentIdx >= 0,
                            onClick = { unduhMenuOpen = true }
                        ) {
                            Text("Download", maxLines = 1, softWrap = false, fontSize = 13.sp)
                        }
                        DropdownMenu(expanded = unduhMenuOpen, onDismissRequest = { unduhMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("JPG — halaman ini jadi gambar") },
                                onClick = {
                                    unduhMenuOpen = false
                                    eksporMenunggu = "jpg"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("PNG — halaman ini jadi gambar") },
                                onClick = {
                                    unduhMenuOpen = false
                                    eksporMenunggu = "png"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("PDF — semua halaman jadi satu berkas") },
                                onClick = {
                                    unduhMenuOpen = false
                                    eksporMenunggu = "pdf"
                                }
                            )
                        }
                    }

                    Button(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        enabled = !isBusy && !sedangHapus,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                        onClick = { jalankanPenghapus() }
                    ) {
                        Text(if (sedangHapus) "Menghapus..." else "Penghapus AI", maxLines = 1, softWrap = false, fontSize = 13.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(statusText, fontSize = 12.sp, color = MutedText, modifier = Modifier.weight(1f))

                    if (pages.size > 1 && currentIdx >= 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = currentIdx > 0,
                                onClick = { currentIdx--; selectedBubbleIdx = -1 }
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Sebelumnya")
                            }
                            Text("${currentIdx + 1}/${pages.size}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            IconButton(
                                enabled = currentIdx < pages.lastIndex,
                                onClick = { currentIdx++; selectedBubbleIdx = -1 }
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Berikutnya")
                            }
                        }
                    }
                }
            }

            Divider(color = BorderSand)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(CanvasBg)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (currentIdx in pages.indices) {
                    val activePage = pages[currentIdx]
                    InteractiveComicCanvas(
                        page = activePage,
                        globalStyle = globalStyle,
                        selectedIdx = selectedBubbleIdx,
                        showGuides = showGuides,
                        eraserMode = eraserMode,
                        brushSize = brushSize,
                        onSelectBubble = { selectedBubbleIdx = it },
                        onUpdateBubble = { idx, updated ->
                            val newBubbles = activePage.bubbles.toMutableList().also { it[idx] = updated }
                            pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = newBubbles) }
                        },
                        onAddStroke = { stroke ->
                            val newStrokes = activePage.eraserStrokes + stroke
                            pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(eraserStrokes = newStrokes) }
                        },
                        manhwa = modeFormat == "manhwa"
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Belum ada halaman", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ketuk tombol Unggah untuk memilih gambar komik atau file PDF.",
                            fontSize = 13.sp,
                            color = MutedText
                        )
                    }
                }
            }

            if (currentIdx in pages.indices && selectedBubbleIdx in pages[currentIdx].bubbles.indices) {
                val activePage = pages[currentIdx]
                val selBubble = activePage.bubbles[selectedBubbleIdx]
                val curStyle = selBubble.customStyle ?: globalStyle

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFEEE8DC))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Kotak #${selectedBubbleIdx + 1}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = InkDark
                        )
                        OutlinedButton(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                            onClick = {
                                val nextScale = (curStyle.fontScale - 10f).coerceAtLeast(50f)
                                val updatedBubble = selBubble.copy(customStyle = curStyle.copy(fontScale = nextScale))
                                val newBubbles = activePage.bubbles.toMutableList().also { it[selectedBubbleIdx] = updatedBubble }
                                pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = newBubbles) }
                            }
                        ) {
                            Text("A-", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("${curStyle.fontScale.toInt()}%", fontSize = 12.sp, color = MutedText)
                        OutlinedButton(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                            onClick = {
                                val nextScale = (curStyle.fontScale + 10f).coerceAtMost(200f)
                                val updatedBubble = selBubble.copy(customStyle = curStyle.copy(fontScale = nextScale))
                                val newBubbles = activePage.bubbles.toMutableList().also { it[selectedBubbleIdx] = updatedBubble }
                                pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = newBubbles) }
                            }
                        ) {
                            Text("A+", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box {
                            var fontMenuOpen by remember { mutableStateOf(false) }
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp),
                                onClick = { fontMenuOpen = true }
                            ) {
                                Text(
                                    when (curStyle.fontKey) {
                                        "patrick" -> "Font: Patrick"
                                        "bangers" -> "Font: Bangers"
                                        "arial" -> "Font: Arial"
                                        else -> "Font: Comic"
                                    },
                                    fontSize = 12.sp
                                )
                            }
                            DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
                                listOf(
                                    "comic" to "Comic Neue (Standar)",
                                    "patrick" to "Patrick Hand (Santai)",
                                    "bangers" to "Bangers (Teriakan)",
                                    "arial" to "Arial Bold (Clean)"
                                ).forEach { (key, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label, fontSize = 13.sp) },
                                        onClick = {
                                            val updatedBubble = selBubble.copy(customStyle = curStyle.copy(fontKey = key))
                                            val newBubbles = activePage.bubbles.toMutableList().also { it[selectedBubbleIdx] = updatedBubble }
                                            pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = newBubbles) }
                                            fontMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Miring: ${curStyle.angle.toInt()}°", fontSize = 12.sp)
                            Slider(
                                value = curStyle.angle,
                                onValueChange = { sudut ->
                                    val updatedBubble = selBubble.copy(customStyle = curStyle.copy(angle = sudut))
                                    val newBubbles = activePage.bubbles.toMutableList().also { it[selectedBubbleIdx] = updatedBubble }
                                    pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = newBubbles) }
                                },
                                valueRange = -45f..45f,
                                colors = SliderDefaults.colors(thumbColor = AccentRed, activeTrackColor = AccentRed),
                                modifier = Modifier.width(150.dp).height(32.dp)
                            )
                        }
                        OutlinedButton(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                            onClick = { showQuickEditDialog = true }
                        ) {
                            Text("Edit Teks", fontSize = 12.sp)
                        }
                        Button(
                            colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                            onClick = {
                                val updated = activePage.bubbles.toMutableList().also { it.removeAt(selectedBubbleIdx) }
                                pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = updated) }
                                selectedBubbleIdx = -1
                            }
                        ) {
                            Text("Hapus", fontSize = 12.sp)
                        }
                    }
                }
            }

            if (currentIdx in pages.indices) {
                val activePage = pages[currentIdx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PanelPaper)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = eraserMode,
                        onClick = { eraserMode = !eraserMode },
                        label = { Text(if (eraserMode) "Kuas Hapus: NYALA" else "Kuas Hapus") }
                    )
                    if (activePage.eraserStrokes.isNotEmpty()) {
                        OutlinedButton(onClick = {
                            val trimmed = activePage.eraserStrokes.dropLast(1)
                            pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(eraserStrokes = trimmed) }
                        }) {
                            Text("Undo")
                        }
                    }
                    OutlinedButton(onClick = {
                        val newBubble = DialogBubble(
                            x = activePage.bitmap.width * 0.3f,
                            y = activePage.bitmap.height * 0.3f,
                            w = max(120f, activePage.bitmap.width * 0.28f),
                            h = max(80f, activePage.bitmap.height * 0.12f),
                            original = "(Kotak Manual)",
                            translated = "TEKS BARU"
                        )
                        val updated = activePage.bubbles + newBubble
                        pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = updated) }
                        selectedBubbleIdx = updated.lastIndex
                    }) {
                        Text("+ Kotak")
                    }
                    Button(
                        onClick = {
                            showSettingsSheet = true
                            },
                        colors = ButtonDefaults.buttonColors(containerColor = InkDark)
                    ) {
                        Text("Dialog (${activePage.bubbles.size})")
                    }
                }
            }
        }
    }

    if (showQuickEditDialog && currentIdx in pages.indices && selectedBubbleIdx in pages[currentIdx].bubbles.indices) {
        val activePage = pages[currentIdx]
        val selBubble = activePage.bubbles[selectedBubbleIdx]
        var draftText by remember(selectedBubbleIdx, selBubble.translated) { mutableStateOf(selBubble.translated) }

        AlertDialog(
            onDismissRequest = { showQuickEditDialog = false },
            containerColor = PanelPaper,
            title = { Text("Edit Dialog #${selectedBubbleIdx + 1}", fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = FontFraunces) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selBubble.original.isNotEmpty()) {
                        Text("Teks asli: ${selBubble.original}", fontSize = 12.sp, color = MutedText)
                    }
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                    onClick = {
                        val updated = activePage.bubbles.toMutableList().also {
                            it[selectedBubbleIdx] = selBubble.copy(translated = draftText)
                        }
                        pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = updated) }
                        showQuickEditDialog = false
                    }
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickEditDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = PanelPaper
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text("Pengaturan Typesetting & Kuas", fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = FontFraunces)
                    Text("Font komik", fontSize = 12.sp, color = MutedText)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "comic" to "Comic Neue",
                            "patrick" to "Patrick Hand",
                            "bangers" to "Bangers",
                            "arial" to "Arial Bold"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = globalStyle.fontKey == key,
                                onClick = { globalStyle = globalStyle.copy(fontKey = key) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text("Perlebar area hapus: ${globalStyle.pad.toInt()}px", fontSize = 12.sp, color = MutedText)
                    Slider(
                        value = globalStyle.pad,
                        onValueChange = { globalStyle = globalStyle.copy(pad = it) },
                        valueRange = -5f..25f,
                        colors = SliderDefaults.colors(thumbColor = AccentRed, activeTrackColor = AccentRed)
                    )
                    Text("Skala ukuran huruf: ${globalStyle.fontScale.toInt()}%", fontSize = 12.sp, color = MutedText)
                    Slider(
                        value = globalStyle.fontScale,
                        onValueChange = { globalStyle = globalStyle.copy(fontScale = it) },
                        valueRange = 60f..150f,
                        colors = SliderDefaults.colors(thumbColor = AccentRed, activeTrackColor = AccentRed)
                    )
                    Text("Kehalusan pinggir (blur): ${globalStyle.blur.toInt()}px", fontSize = 12.sp, color = MutedText)
                    Slider(
                        value = globalStyle.blur,
                        onValueChange = { globalStyle = globalStyle.copy(blur = it) },
                        valueRange = 0f..12f,
                        colors = SliderDefaults.colors(thumbColor = AccentRed, activeTrackColor = AccentRed)
                    )
                    Text("Ukuran kuas penghapus: ${brushSize.toInt()}px", fontSize = 12.sp, color = MutedText)
                    Slider(
                        value = brushSize,
                        onValueChange = { brushSize = it },
                        valueRange = 6f..100f,
                        colors = SliderDefaults.colors(thumbColor = AccentRed, activeTrackColor = AccentRed)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = globalStyle.outline,
                            onCheckedChange = { globalStyle = globalStyle.copy(outline = it) },
                            colors = CheckboxDefaults.colors(checkedColor = AccentRed)
                        )
                        Text("Garis tepi teks (outline kontras)", fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = showGuides,
                            onCheckedChange = { showGuides = it },
                            colors = CheckboxDefaults.colors(checkedColor = AccentRed)
                        )
                        Text("Tampilkan garis bantu kotak edit", fontSize = 13.sp)
                    }
                }

                item {
                    Divider(color = BorderSand)
                    Text("Penghapus AI", fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFraunces)
                    Text(
                        "Model terpasang: ${modelAktif?.let { PenghapusAi.info(it).nama } ?: "belum ada"}",
                        fontSize = 12.sp, color = MutedText
                    )
                    OutlinedButton(onClick = { showSettingsSheet = false; showModelSheet = true }) {
                        Text("Kelola Model Penghapus")
                    }
                }

                item {
                    Divider(color = BorderSand)
                    Text("Pekerjaan Tersimpan", fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFraunces)
                    Text("Simpan pekerjaan ini supaya bisa dilanjutkan lagi nanti. Maksimal 3 simpanan di HP.", fontSize = 12.sp, color = MutedText)
                    Button(
                        onClick = { simpanKerjaSekarang() },
                        enabled = !kerjaSibuk && pages.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = InkDark),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Simpan Pekerjaan Ini", maxLines = 1)
                    }
                    if (daftarKerja.isEmpty()) {
                        Text("Belum ada pekerjaan tersimpan.", fontSize = 12.sp, color = MutedText)
                    }
                    daftarKerja.forEach { info ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(info.nama, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${info.jumlahHalaman} halaman \u00b7 " + SimpleDateFormat("dd MMM yyyy, HH.mm", Locale("id", "ID")).format(Date(info.dibuat)),
                                fontSize = 12.sp, color = MutedText
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (pages.isNotEmpty()) kerjaKonfirmasi = info else muatKerja(info)
                                    },
                                    enabled = !kerjaSibuk,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text("Lanjutkan", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { hapusKerja(info) },
                                    enabled = !kerjaSibuk,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text("Hapus", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                    Text("${daftarKerja.size} dari 3 simpanan terpakai", fontSize = 12.sp, color = MutedText)
                }

                item {
                    Divider(color = BorderSand)
                    Text("Kunci API", fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFraunces)
                    Text("Daftarkan kunci AI milikmu sendiri (maksimal 5). Terjemahan selalu memakai kunci ini — Bubble tidak menyediakan kunci server.", fontSize = 12.sp, color = MutedText)
                    OutlinedTextField(
                        value = namaKunciBaru,
                        onValueChange = { namaKunciBaru = it },
                        label = { Text("Nama kunci (mis. Gemini saya)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nilaiKunciBaru,
                        onValueChange = { nilaiKunciBaru = it },
                        label = { Text("Kunci API") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val nilai = nilaiKunciBaru.trim()
                            when {
                                nilai.isEmpty() -> statusText = "Isi dulu kunci API-nya."
                                kunciSendiri.size >= 5 -> statusText = "Maksimal 5 kunci. Hapus salah satu dulu."
                                kunciSendiri.any { it.kunci == nilai } -> statusText = "Kunci itu sudah terdaftar."
                                else -> {
                                    val penyedia = RielApi.deteksiPenyedia(namaKunciBaru, nilai)
                                    val namaFinal = namaKunciBaru.trim().ifEmpty {
                                        (penyedia?.let { RielApi.labelPenyedia(it) } ?: "Kunci") + " " + (kunciSendiri.size + 1)
                                    }
                                    val baru = kunciSendiri + KunciSendiri(namaFinal, nilai)
                                    kunciSendiri = baru
                                    simpanKunciSendiri(baru)
                                    namaKunciBaru = ""
                                    nilaiKunciBaru = ""
                                    statusText = if (penyedia != null) {
                                        "Kunci \"$namaFinal\" ditambahkan. Terdeteksi: ${RielApi.labelPenyedia(penyedia)}."
                                    } else {
                                        "Kunci \"$namaFinal\" ditambahkan, tapi penyedianya belum dikenali. Tulis nama penyedianya (mis. Gemini) di nama kunci supaya bisa dipakai."
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = InkDark)
                    ) {
                        Text("Tambah Kunci", maxLines = 1)
                    }
                    kunciSendiri.forEach { k ->
                        val penyedia = RielApi.deteksiPenyedia(k.nama, k.kunci)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(k.nama, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    if (penyedia != null) "Terdeteksi: ${RielApi.labelPenyedia(penyedia)}" else "Belum dikenali",
                                    fontSize = 12.sp,
                                    color = if (penyedia != null) MutedText else AccentRed
                                )
                            }
                            OutlinedButton(onClick = {
                                val baru = kunciSendiri - k
                                kunciSendiri = baru
                                simpanKunciSendiri(baru)
                                statusText = "Kunci dihapus: ${k.nama}."
                            }) {
                                Text("Hapus")
                            }
                        }
                    }
                }



                if (currentIdx in pages.indices) {
                    val activePage = pages[currentIdx]
                    item {
                        Divider(color = BorderSand)
                        Text("Daftar Dialog (${activePage.bubbles.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFraunces)
                    }
                    itemsIndexed(activePage.bubbles) { idx, bubble ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = BgPaper),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, BorderSand, RoundedCornerShape(12.dp))
                                .clickable { selectedBubbleIdx = idx }
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .background(if (idx == selectedBubbleIdx) AccentRed else InkDark, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("${idx + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                        }
                                        Text("Dialog #${idx + 1}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    TextButton(onClick = {
                                        val updated = activePage.bubbles.toMutableList().also { it.removeAt(idx) }
                                        pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = updated) }
                                        selectedBubbleIdx = -1
                                    }) {
                                        Text("Hapus", color = AccentRedDark)
                                    }
                                }
                                if (bubble.original.isNotEmpty()) {
                                    Text(bubble.original, fontSize = 12.sp, color = MutedText)
                                }
                                OutlinedTextField(
                                    value = bubble.translated,
                                    onValueChange = { newText ->
                                        val updated = activePage.bubbles.toMutableList().also {
                                            it[idx] = bubble.copy(translated = newText)
                                        }
                                        pages = pages.toMutableList().also { it[currentIdx] = activePage.copy(bubbles = updated) }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    if (eksporMenunggu != null) {
        AlertDialog(
            onDismissRequest = { eksporMenunggu = null },
            title = { Text("Pilih ukuran hasil", fontFamily = FontFraunces, fontWeight = FontWeight.Bold) },
            text = { Text("Maksimal: kualitas tertinggi, berkas terbesar. Standar: seperti hasil biasa. Minimal: berkas jauh lebih kecil, gambar diperkecil.", fontSize = 12.sp, color = MutedText) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { val f = eksporMenunggu!!; eksporMenunggu = null; jalankanEkspor(f, "maksimal") },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
                    ) { Text("Maksimal") }
                    OutlinedButton(onClick = { val f = eksporMenunggu!!; eksporMenunggu = null; jalankanEkspor(f, "standar") }) { Text("Standar") }
                    OutlinedButton(onClick = { val f = eksporMenunggu!!; eksporMenunggu = null; jalankanEkspor(f, "minimal") }) { Text("Minimal") }
                }
            },
            dismissButton = {
                TextButton(onClick = { eksporMenunggu = null }) { Text("Batal") }
            }
        )
    }

    if (tampilPopupFormat) {
        ModalBottomSheet(
            onDismissRequest = { tampilPopupFormat = false },
            containerColor = BgPaper
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ini manga atau manhwa?", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkDark)
                Text(
                    "Pilih formatnya, fitur terjemahan menyesuaikan.",
                    fontSize = 14.sp,
                    color = MutedText
                )
                Spacer(Modifier.height(6.dp))
                listOf(
                    Triple("manga", "Manga", "Halaman, hitam putih, balon dialog"),
                    Triple("manhwa", "Manhwa", "Strip panjang berwarna")
                ).forEach { (nilai, label, keterangan) ->
                    val terpilih = modeFormat == nilai
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .border(
                                width = if (terpilih) 1.5.dp else 1.dp,
                                color = if (terpilih) AccentRed else BorderSand,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                modeFormat = nilai
                                context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
                                    .edit().putString("format_komik", nilai).apply()
                                tampilPopupFormat = false
                                statusText = if (nilai == "manhwa") {
                                    "${pages.size} potongan siap. Mode manhwa: strip digabung per lembar saat diterjemahkan."
                                } else {
                                    "${pages.size} halaman siap diterjemahkan."
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkDark)
                            Text(keterangan, fontSize = 14.sp, color = MutedText)
                        }
                        if (terpilih) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Terpilih",
                                tint = AccentRed,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
                Text("Pilihan terakhir diingat.", fontSize = 13.sp, color = MutedText)
            }
        }
    }

    if (pilihTampil) {
        val jumlahPilih = pilihanHalaman.size
        val manhwaMode = modeFormat == "manhwa"
        val jumlahLembar = remember(pilihanHalaman, modeFormat, pages) {
            if (manhwaMode) kelompokBerurutan(pilihanHalaman.sorted()).sumOf { buatLembar(it, ukuranHalaman()).size } else 0
        }
        ModalBottomSheet(
            onDismissRequest = { pilihTampil = false },
            containerColor = BgPaper
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Pilih Halaman", fontSize = 26.sp, fontFamily = FontFraunces, fontWeight = FontWeight.Bold, color = InkDark)
                Text(
                    "Centang halaman yang mau dikirim. Semua yang dicentang dikirim dalam satu kali kirim.",
                    fontSize = 13.sp, color = MutedText
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { pilihanHalaman = pages.indices.toSet() }) {
                        Text("Centang Semua", color = AccentRed, fontWeight = FontWeight.Bold)
                    }
                    Text("|", color = BorderSand)
                    TextButton(onClick = { pilihanHalaman = emptySet() }) {
                        Text("Kosongkan", color = InkDark)
                    }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    itemsIndexed(pages) { i, halaman ->
                        val dicentang = i in pilihanHalaman
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                pilihanHalaman = if (dicentang) pilihanHalaman - i else pilihanHalaman + i
                            }.padding(vertical = 6.dp)
                        ) {
                            val mini = remember(halaman.bitmap) {
                                val src = halaman.bitmap
                                val potongH = minOf(src.height, maxOf(1, src.width * 3 / 4))
                                val potong = Bitmap.createBitmap(src, 0, 0, src.width, potongH)
                                Bitmap.createScaledBitmap(potong, 128, 96, true)
                            }
                            Image(
                                bitmap = mini.asImageBitmap(),
                                contentDescription = "Halaman ${i + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 64.dp, height = 48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, BorderSand, RoundedCornerShape(6.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Halaman ${i + 1}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkDark)
                                Text(
                                    "${halaman.name} \u2022 ${halaman.bitmap.width}\u00d7${halaman.bitmap.height}",
                                    fontSize = 12.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Checkbox(
                                checked = dicentang,
                                onCheckedChange = { nilai ->
                                    pilihanHalaman = if (nilai) pilihanHalaman + i else pilihanHalaman - i
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = AccentRed,
                                    checkmarkColor = Color.White,
                                    uncheckedColor = MutedText
                                )
                            )
                        }
                        Divider(color = BorderSand)
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .background(TintRed, RoundedCornerShape(10.dp))
                        .border(1.dp, AccentRed, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        when {
                            jumlahPilih == 0 -> "Belum ada halaman dicentang."
                            manhwaMode -> "$jumlahPilih potongan dicentang = dijahit, dikirim $jumlahLembar lembar"
                            else -> "$jumlahPilih halaman dicentang = 1 kali kirim ke Gemini"
                        },
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkDark
                    )
                }
                if (!manhwaMode && jumlahPilih > 6) {
                    Text(
                        "Makin banyak sekali kirim, huruf makin kecil di mata AI.",
                        fontSize = 12.sp, color = AccentRed
                    )
                }
                Button(
                    onClick = {
                        val target = pilihanHalaman.sorted()
                        pilihTampil = false
                        if (target.isNotEmpty()) jalankanMassal(target)
                    },
                    enabled = jumlahPilih > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = InkDark, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(
                        if (manhwaMode) "Kirim $jumlahPilih Potongan" else "Kirim $jumlahPilih Halaman",
                        fontSize = 16.sp, fontWeight = FontWeight.Bold
                    )
                }
                TextButton(
                    onClick = { pilihTampil = false },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Batal", color = InkDark, fontSize = 15.sp)
                }
            }
        }
    }

    if (kerjaKonfirmasi != null) {
        val infoKonfirmasi = kerjaKonfirmasi!!
        AlertDialog(
            onDismissRequest = { kerjaKonfirmasi = null },
            title = { Text("Muat pekerjaan tersimpan?") },
            text = {
                Text("Pekerjaan yang sedang dibuka akan terganti oleh \"${infoKonfirmasi.nama}\". Kalau pekerjaan ini belum disimpan, simpan dulu.")
            },
            confirmButton = {
                Button(
                    onClick = { kerjaKonfirmasi = null; muatKerja(infoKonfirmasi) },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
                ) {
                    Text("Muat")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { kerjaKonfirmasi = null }) {
                    Text("Batal")
                }
            }
        )
    }

    if (tampilPopupMati) {
        AlertDialog(
            onDismissRequest = { tampilPopupMati = false },
            containerColor = PanelPaper,
            title = { Text("Penghapus mati", fontWeight = FontWeight.Bold, fontFamily = FontFraunces) },
            text = {
                Text(
                    "Model penghapus yang sedang dipakai dalam keadaan mati, jadi Penghapus AI tidak bekerja. Nyalakan lagi lewat panel Kelola Model Penghapus.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                    onClick = { tampilPopupMati = false }
                ) {
                    Text("OK")
                }
            }
        )
    }

    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { if (unduhKunci == null) showModelSheet = false },
            containerColor = PanelPaper
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Penghapus AI", fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = FontFraunces)
                Text(
                    "Menghapus teks asli yang menempel di gambar — tulisan tangan, teks miring, tulisan di benda — sebelum diganti terjemahan. Model diunduh sekali, sesudah itu jalan tanpa internet. Tanpa model pun aplikasi bekerja seperti biasa.",
                    fontSize = 12.sp, color = MutedText
                )
                PenghapusAi.SEMUA.forEach { info ->
                    val terpasangIni = PenghapusAi.terpasang(context, info.kunci)
                    val aktifIni = modelAktif == info.kunci
                    val nyalaIni = modelNyala[info.kunci] != false
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BgPaper),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSand, RoundedCornerShape(12.dp))
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(info.nama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (aktifIni && nyalaIni) {
                                    Text("Dipakai", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OkGreen)
                                } else if (aktifIni) {
                                    Text("Dipakai · Mati", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentRedDark)
                                } else if (terpasangIni && nyalaIni) {
                                    Text("Terpasang", fontSize = 12.sp, color = OkGreen)
                                } else if (terpasangIni) {
                                    Text("Terpasang · Mati", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentRedDark)
                                }
                            }
                            Text(info.keterangan, fontSize = 12.sp, color = MutedText)
                            if (unduhKunci == info.kunci) {
                                LinearProgressIndicator(
                                    progress = { unduhProgres },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = AccentRed
                                )
                                Text("Mengunduh... ${(unduhProgres * 100).toInt()}%", fontSize = 12.sp, color = MutedText)
                            } else if (!terpasangIni) {
                                Button(
                                    enabled = unduhKunci == null,
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                                    onClick = {
                                        scope.launch {
                                            unduhKunci = info.kunci
                                            unduhProgres = 0f
                                            try {
                                                PenghapusAi.unduh(context, info.kunci) { p -> unduhProgres = p }
                                                modelAktif = info.kunci
                                                context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
                                                    .edit().putString("model_penghapus_aktif", info.kunci).apply()
                                                statusText = "Model penghapus ${info.nama} terpasang dan siap dipakai."
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Unduh gagal: ${e.message}", Toast.LENGTH_LONG).show()
                                            } finally {
                                                unduhKunci = null
                                            }
                                        }
                                    }
                                ) {
                                    Text("Unduh")
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!aktifIni) {
                                        OutlinedButton(onClick = {
                                            modelAktif = info.kunci
                                            context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
                                                .edit().putString("model_penghapus_aktif", info.kunci).apply()
                                        }) {
                                            Text("Pakai")
                                        }
                                    }
                                    OutlinedButton(onClick = {
                                        PenghapusAi.hapusModel(context, info.kunci)
                                        if (modelAktif == info.kunci) {
                                            modelAktif = PenghapusAi.SEMUA
                                                .firstOrNull { it.kunci != info.kunci && PenghapusAi.terpasang(context, it.kunci) }
                                                ?.kunci
                                        }
                                        statusText = "Model penghapus ${info.nama} dihapus."
                                    }) {
                                        Text("Hapus")
                                    }
                                    OutlinedButton(onClick = {
                                        val baru = !nyalaIni
                                        modelNyala = modelNyala + (info.kunci to baru)
                                        context.getSharedPreferences("bubble_prefs", Context.MODE_PRIVATE)
                                            .edit().putBoolean("model_nyala_${info.kunci}", baru).apply()
                                        statusText = if (baru) {
                                            "Penghapus ${info.nama} dinyalakan."
                                        } else {
                                            "Penghapus ${info.nama} dimatikan."
                                        }
                                    }) {
                                        Text(if (nyalaIni) "Matikan" else "Nyalakan")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
