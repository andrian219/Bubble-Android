package com.riellabs.rieltl

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object RielApi {
    private const val API_BASE = "https://bubble-api.riel.workers.dev"
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    private val modelLabelMap = mapOf(
        "gemini-3.6-flash" to "Gemini 3.6 Flash",
        "gemini-3-flash-preview" to "Gemini 3 Flash",
        "gemini-3.8-flash" to "Gemini 3.8 Flash",
        "qwen/qwen3.8-27b" to "Groq Qwen Vision",
        "cohere/command-a-vision" to "xKiro Command Vision",
        "mistralai/mistral-large-2512" to "xKiro Mistral Large"
    )

    suspend fun verifyToken(token: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$API_BASE/auth/me")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            val json = JSONObject(bodyStr.ifEmpty { "{}" })
            if (!res.isSuccessful) {
                val msg = json.optJSONObject("error")?.optString("message")
                    ?: "Token/API Key tidak valid (${res.code})"
                throw IllegalStateException(msg)
            }
            json.optString("email", "Pengguna Bubble Pro")
        }
    }

    suspend fun authEmail(
        endpoint: String,
        email: String,
        password: String,
        turnstileToken: String
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("turnstileToken", turnstileToken)
        }
        val req = Request.Builder()
            .url("$API_BASE$endpoint")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            val json = JSONObject(bodyStr.ifEmpty { "{}" })
            if (!res.isSuccessful) {
                val msg = json.optJSONObject("error")?.optString("message")
                    ?: "Autentikasi gagal (${res.code})"
                throw IllegalStateException(msg)
            }
            val token = json.getString("token")
            val userEmail = json.optString("email", email)
            token to userEmail
        }
    }





    // Aturan gaya terjemahan diambil dari server (Worker GET /gaya) sekali per sesi,
    // supaya perubahan gaya tidak perlu update APK. Bila server tidak terjangkau,
    // dipakai salinan bawaan (GAYA_BAWAAN) di bawah.
    @Volatile
    private var gayaServer: String? = null

    @Volatile
    private var gayaSudahDicoba: Boolean = false

    suspend fun muatGayaDariServer(token: String) {
        if (gayaSudahDicoba) return
        gayaSudahDicoba = true
        try {
            val req = Request.Builder()
                .url("$API_BASE/gaya")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    val teks = JSONObject(res.body?.string().orEmpty()).optString("gaya").trim()
                    if (teks.isNotEmpty()) gayaServer = teks
                }
            }
        } catch (e: Exception) {
            // Diabaikan: gaya bawaan dipakai.
        }
    }

    private fun gayaAktif(): String = gayaServer ?: GAYA_BAWAAN

    private const val GAYA_BAWAAN = """
TRANSLATION STYLE (mandatory):
- Write natural, casual everyday Indonesian, the way young Indonesians actually talk. Never stiff, formal, or textbook-like.
- Always use \"aku\" and \"kamu\" for first and second person. Never \"saya\", \"Anda\", \"gue\", \"lu\", or \"kau\".
- Match the register to the character: school kids and teenagers speak relaxed everyday talk; adults, teachers, or formal scenes may sound a bit more neutral and tidy, but still never textbook-stiff.
- Prefer everyday words over formal ones: \"kenapa\" not \"mengapa\"; avoid \"hendak\" and stiff phrasing when a simpler everyday word works.
- In relaxed dialogue, everyday spoken forms are welcome: \"gak\" or \"nggak\" instead of \"tidak\", \"udah\", \"banget\", \"gimana\", \"bilang gitu\", and colloquial \"-in\" verb endings (\"bantuin\", \"lupain\", \"selesain\") where they sound natural.
- Never translate word for word. Rephrase into how Indonesians actually say it: never \"Aku tidak pikir mereka akan melakukan itu\"; write \"Kurasa mereka nggak bakal gitu\" instead.
- Do not leave stray English words behind (no \"typical\", \"simple\", \"please\", \"LOL\") unless the word is an established term or a name.
- Spelling must be clean: write \"cewek\" and \"cowok\" in full; the suffixes \"-ku\", \"-mu\", \"-nya\" always attach to the word (never \"akses nya\" or \"PR ku\"); \"berisiko\" not \"beresiko\"; never use \"dimana\" as a conjunction.
- Preserve the original emotion, tone, jokes, and teasing exactly. If a line is playful, embarrassed, or angry, the translation must sound that way too.
- Laughter is written \"HAHAHA\" or \"HEH HEH\", never \"wkwk\".
- Keep Japanese honorifics and suffixes (-san, -kun, -chan, senpai, sensei) and all character names untranslated.
- Keep lines short and punchy so they fit speech bubbles. Never drop meaning; rephrase more concisely instead.
- Indonesian chat particles like \"sih\", \"kok\", \"deh\", \"dong\", \"nih\", \"kan\" may be used sparingly to make dialogue sound alive.
- Sound effects (SFX lettering) are not translated.
"""

    private fun bangunPrompt(sourceLang: String, manhwa: Boolean = false, tumpukan: Int = 0): String = """
You are a professional manga/comic scanlation OCR and translator.
Detect ALL speech bubbles, thought bubbles, narration boxes, and dialogue text on this page (Source language: $sourceLang).
ALSO detect free-floating text that is NOT inside any bubble: handwritten side notes, tilted or vertical writing, and text printed on objects in the scene (signs, books, phone screens, shirts, labels). Handwritten notes that carry meaning count as free text; pure sound-effect lettering (SFX) is still skipped.
For each detected text:
1. "box_2d": normalized [ymin, xmin, ymax, xmax] (0 to 1000) tightly enclosing the original text itself.
2. "original": exact original text.
3. "translated": the Indonesian translation, following the TRANSLATION STYLE below.
4. "bg_color": hex color of the bubble background (e.g. "#FFFFFF" or "#000000"). For free text, use the dominant color of the artwork directly behind the text.
5. "text_color": contrasting hex text color ("#000000" or "#FFFFFF").
6. "type": "bubble" when the text sits inside a speech/thought bubble or a narration box; "free" when the text floats freely on the artwork.

${gayaAktif()}
${if (manhwa) "\nMANHWA STRIP CONTEXT: This image is a vertical color webtoon strip made of consecutive slices stacked together. Dialogue often floats OUTSIDE bubbles directly on colored artwork; detect it as type \"free\" with bg_color set to the dominant artwork color directly behind the text so it can be covered. Keep reading order top to bottom across slice boundaries. Skip pure sound-effect lettering (SFX), watermarks, and scanlator credits. Narration or dialogue boxes cut off at the top or bottom edge of this sheet must still be reported if their text is readable; never invent text that is not readable. Consecutive sheets overlap, so content at an edge also appears whole in a neighbouring sheet.\n" else ""}
${if (tumpukan > 0) "\nSTACKED PAGES CONTEXT: This single image contains $tumpukan separate manga pages stacked vertically in reading order, each page separated from the next by a solid dark band. The dark bands are separators added by the app, not artwork: ignore them and never report text on them. Detect and translate the texts of EVERY page, top to bottom. box_2d coordinates are relative to the whole stacked image. Never merge texts from different pages and never let a box cross a dark band.\n" else ""}
Return ONLY a valid JSON array.
    """.trimIndent()

    private fun parseBubbles(rawText: String, imgW: Float, imgH: Float): List<DialogBubble> {
        val bersih = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        return parseBubblesArray(JSONArray(bersih), imgW, imgH)
    }

    private fun parseBubblesArray(arr: JSONArray, imgW: Float, imgH: Float): List<DialogBubble> {
        val bubbles = mutableListOf<DialogBubble>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val box = obj.getJSONArray("box_2d")
            val ymin = box.getDouble(0).toFloat()
            val xmin = box.getDouble(1).toFloat()
            val ymax = box.getDouble(2).toFloat()
            val xmax = box.getDouble(3).toFloat()
            bubbles.add(
                DialogBubble(
                    x = (xmin / 1000f) * imgW,
                    y = (ymin / 1000f) * imgH,
                    w = ((xmax - xmin) / 1000f) * imgW,
                    h = ((ymax - ymin) / 1000f) * imgH,
                    original = obj.optString("original", ""),
                    translated = obj.optString("translated", ""),
                    bgColorHex = obj.optString("bg_color", "#FFFFFF"),
                    textColorHex = obj.optString("text_color", "#000000"),
                    jenis = if (obj.optString("type", "bubble") == "free") "bebas" else "balon"
                )
            )
        }
        return bubbles
    }

    fun deteksiPenyedia(nama: String, kunci: String): String? {
        val n = nama.lowercase()
        return when {
            kunci.startsWith("AIza") -> "gemini"
            kunci.startsWith("gsk_") -> "groq"
            n.contains("openrouter") -> "openrouter"
            n.contains("openai") || n.contains("gpt") || kunci.startsWith("sk-") -> "openai"
            n.contains("gemini") || n.contains("google") -> "gemini"
            n.contains("groq") -> "groq"
            else -> null
        }
    }

    fun labelPenyedia(p: String): String = when (p) {
        "gemini" -> "Gemini"
        "groq" -> "Groq"
        "openai" -> "OpenAI"
        "openrouter" -> "OpenRouter"
        else -> p
    }

    suspend fun translatePageDirect(
        page: ComicPage,
        sourceLang: String,
        selectedModel: String,
        kunci: String,
        penyedia: String
    ): List<DialogBubble> = withContext(Dispatchers.IO) {
        val base64Img = MediaHelper.bitmapToBase64(page.bitmap)
        val rawText = panggilAi(bangunPrompt(sourceLang), base64Img, selectedModel, kunci, penyedia)
        parseBubbles(rawText, page.bitmap.width.toFloat(), page.bitmap.height.toFloat())
    }

    // Satu lembar manhwa = satu permintaan AI lewat jalur kunci yang sama.
    // Lembar dikirim utuh (maks 900x4000, JPEG 85 seperti web), tidak
    // diperkecil ke 1100 seperti halaman manga. Hasilnya kotak mentah
    // terhadap lembar; pemetaan balik ke potongan ada di Manhwa.kt.
    suspend fun translateLembarDirect(
        lembarBitmap: android.graphics.Bitmap,
        sourceLang: String,
        selectedModel: String,
        kunci: String,
        penyedia: String,
        manhwa: Boolean = true,
        jumlahHalaman: Int = 0
    ): List<KotakMentah> = withContext(Dispatchers.IO) {
        // Tumpukan manga dikirim utuh; memperkecil ke 3000 akan menghancurkan hurufnya.
        val maksSisi = if (manhwa) 4000 else maxOf(lembarBitmap.width, lembarBitmap.height)
        val base64Img = MediaHelper.bitmapToBase64(lembarBitmap, maksSisi = maksSisi, kualitas = 85)
        val rawText = panggilAi(bangunPrompt(sourceLang, manhwa = manhwa, tumpukan = jumlahHalaman), base64Img, selectedModel, kunci, penyedia)
        parseKotakMentah(rawText)
    }

    private fun panggilAi(
        prompt: String,
        base64Img: String,
        selectedModel: String,
        kunci: String,
        penyedia: String
    ): String = when (penyedia) {
        "gemini" -> panggilGeminiLangsung(prompt, base64Img, selectedModel, kunci)
        else -> panggilOpenAiCompat(prompt, base64Img, penyedia, kunci)
    }

    // Urai jawaban AI jadi kotak mentah. Kotak yang bentuknya rusak tidak
    // menggagalkan seluruh lembar: angkanya jadi NaN dan dibuang saat
    // pemetaan (petakanHasilLembar).
    private fun parseKotakMentah(rawText: String): List<KotakMentah> {
        val bersih = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val arr = JSONArray(bersih)
        val hasil = mutableListOf<KotakMentah>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val box = obj.optJSONArray("box_2d")
            fun angka(j: Int): Float =
                if (box != null && box.length() > j) box.optDouble(j, Double.NaN).toFloat() else Float.NaN
            hasil.add(
                KotakMentah(
                    ymin = angka(0),
                    xmin = angka(1),
                    ymax = angka(2),
                    xmax = angka(3),
                    original = obj.optString("original", ""),
                    translated = obj.optString("translated", ""),
                    bgColorHex = obj.optString("bg_color", "#FFFFFF"),
                    textColorHex = obj.optString("text_color", "#000000"),
                    jenis = if (obj.optString("type", "bubble") == "free") "bebas" else "balon"
                )
            )
        }
        return hasil
    }

    private fun panggilGeminiLangsung(
        prompt: String,
        base64Img: String,
        selectedModel: String,
        kunci: String
    ): String {
        val modelDipakai = if (selectedModel.startsWith("gemini")) selectedModel else "gemini-3-flash-preview"
        val parts = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            put(JSONObject().put("inline_data", JSONObject().apply {
                put("mime_type", "image/jpeg")
                put("data", base64Img)
            }))
        }
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            put("generationConfig", JSONObject().apply {
                put("response_mime_type", "application/json")
                put("temperature", 0.5)
            })
        }
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$modelDipakai:generateContent")
            .header("x-goog-api-key", kunci)
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val pesan = JSONObject(bodyStr.ifEmpty { "{}" }).optJSONObject("error")
                    ?.optString("message") ?: "Gemini menolak (${res.code})"
                throw IllegalStateException(pesan)
            }
            return JSONObject(bodyStr).getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        }
    }

    private fun panggilOpenAiCompat(
        prompt: String,
        base64Img: String,
        penyedia: String,
        kunci: String
    ): String {
        val (baseUrl, model) = when (penyedia) {
            "groq" -> "https://api.groq.com/openai/v1" to "qwen/qwen3.8-27b"
            "openrouter" -> "https://openrouter.ai/api/v1" to "openai/gpt-4o-mini"
            else -> "https://api.openai.com/v1" to "gpt-4o-mini"
        }
        val content = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", prompt + "\n\nReturn ONLY the JSON array, with no markdown fences and no other text."))
            put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Img")))
        }
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            put("temperature", 0.5)
        }
        val req = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $kunci")
            .header("User-Agent", "groq-python/1.0")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val pesan = JSONObject(bodyStr.ifEmpty { "{}" }).optJSONObject("error")
                    ?.optString("message") ?: "Penyedia menolak (${res.code})"
                throw IllegalStateException(pesan)
            }
            return JSONObject(bodyStr).getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }


}


