package com.riellabs.rieltl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

fun sampleBubbleColor(bitmap: Bitmap, x: Float, y: Float, w: Float, h: Float, fallbackHex: String): Int {
    val insetX = min(8f, w * 0.14f)
    val insetY = min(8f, h * 0.14f)
    val left = x + insetX
    val right = x + w - insetX
    val top = y + insetY
    val bottom = y + h - insetY
    val midX = x + w / 2f
    val midY = y + h / 2f

    val pts = listOf(
        Pair(left, top),
        Pair(midX, top),
        Pair(right, top),
        Pair(left, midY),
        Pair(right, midY),
        Pair(left, bottom),
        Pair(midX, bottom),
        Pair(right, bottom),
        Pair(midX, midY)
    )

    data class PixelSample(val r: Int, val g: Int, val b: Int, val lum: Int)
    val samples = mutableListOf<PixelSample>()

    for ((px, py) in pts) {
        val cx = px.roundToInt().coerceIn(0, bitmap.width - 1)
        val cy = py.roundToInt().coerceIn(0, bitmap.height - 1)
        val pixel = bitmap.getPixel(cx, cy)
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        val lum = (r * 299 + g * 587 + b * 114) / 1000
        samples.add(PixelSample(r, g, b, lum))
    }

    if (samples.isEmpty()) {
        return try {
            Color.parseColor(fallbackHex)
        } catch (_: Exception) {
            Color.WHITE
        }
    }

    val brightSamples = samples.filter { it.lum >= 175 }
    val chosen = if (brightSamples.size >= 3) {
        brightSamples
    } else {
        val darkSamples = samples.filter { it.lum < 85 }
        if (darkSamples.size >= 5) darkSamples else samples
    }

    var r = 0
    var g = 0
    var b = 0
    for (s in chosen) {
        r += s.r
        g += s.g
        b += s.b
    }
    val avgR = r / chosen.size
    val avgG = g / chosen.size
    val avgB = b / chosen.size

    return if (avgR > 225 && avgG > 225 && avgB > 225) {
        Color.WHITE
    } else {
        Color.rgb(avgR, avgG, avgB)
    }
}

private fun isColorDark(colorInt: Int): Boolean {
    val brightness = (Color.red(colorInt) * 299 + Color.green(colorInt) * 587 + Color.blue(colorInt) * 114) / 1000
    return brightness < 128
}

private fun wrapText(paint: Paint, text: String, maxWidth: Float): List<String> {
    val words = text.split(" ")
    val lines = mutableListOf<String>()
    var line = words.firstOrNull().orEmpty()
    for (i in 1 until words.size) {
        val test = "$line ${words[i]}"
        if (paint.measureText(test) <= maxWidth) {
            line = test
        } else {
            lines.add(line)
            line = words[i]
        }
    }
    lines.add(line)
    return lines
}

object FontKomik {
    private val cache = mutableMapOf<String, Typeface>()

    fun ambil(context: Context, fontKey: String): Typeface {
        cache[fontKey]?.let { return it }
        val tf = when (fontKey) {
            "patrick" -> ResourcesCompat.getFont(context, R.font.patrick_hand)
            "bangers" -> ResourcesCompat.getFont(context, R.font.bangers)
            "arial" -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            else -> ResourcesCompat.getFont(context, R.font.comic_neue_bold)
        } ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        cache[fontKey] = tf
        return tf
    }

    fun perluTebalPalsu(fontKey: String): Boolean = fontKey == "patrick" || fontKey == "bangers"
}

fun renderPageToAndroidCanvas(
    canvas: Canvas,
    context: Context,
    page: ComicPage,
    globalStyle: BubbleStyle,
    selectedIdx: Int,
    showGuides: Boolean,
    activeStroke: BrushStroke? = null,
    eraserPreview: Pair<Offset, Float>? = null,
    overrideBubble: Pair<Int, DialogBubble>? = null,
    manhwa: Boolean = false
) {
    canvas.drawBitmap(page.bitmap, 0f, 0f, null)

    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val allStrokes = if (activeStroke != null) page.eraserStrokes + activeStroke else page.eraserStrokes
    for (s in allStrokes) {
        if (s.points.isEmpty()) continue
        strokePaint.color = s.colorInt
        strokePaint.strokeWidth = s.size
        val path = Path()
        path.moveTo(s.points[0].first, s.points[0].second)
        for (i in 1 until s.points.size) {
            path.lineTo(s.points[i].first, s.points[i].second)
        }
        if (s.points.size == 1) {
            canvas.drawCircle(s.points[0].first, s.points[0].second, s.size / 2f, strokePaint)
        } else {
            canvas.drawPath(path, strokePaint)
        }
    }

    val ovalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }

    page.bubbles.forEachIndexed { idx, rawBubble ->
        val b = if (overrideBubble != null && overrideBubble.first == idx) overrideBubble.second else rawBubble
        val st = b.customStyle ?: globalStyle
        val tfKomik = FontKomik.ambil(context, st.fontKey)
        textFillPaint.typeface = tfKomik
        textStrokePaint.typeface = tfKomik
        val tebalPalsu = FontKomik.perluTebalPalsu(st.fontKey)
        textFillPaint.isFakeBoldText = tebalPalsu
        textStrokePaint.isFakeBoldText = tebalPalsu
        // Manhwa: bidang penutup teks asli diperlebar 7px (dialog sering
        // menempel langsung di gambar berwarna), seperti web.
        val padEfektif = st.pad + if (manhwa) 7f else 0f
        val bx = b.x - padEfektif
        val by = b.y - padEfektif
        val bw = max(20f, b.w + padEfektif * 2f)
        val bh = max(20f, b.h + padEfektif * 2f)

        val bebasTerhapus = b.jenis == "bebas" && b.sudahHapus
        val bgColor = sampleBubbleColor(page.bitmap, bx, by, bw, bh, b.bgColorHex)
        val putar = st.angle
        if (putar != 0f) {
            canvas.save()
            canvas.rotate(putar, bx + bw / 2f, by + bh / 2f)
        }
        if (!bebasTerhapus) {
            ovalPaint.color = bgColor
            ovalPaint.maskFilter = if (st.blur > 0f) {
                BlurMaskFilter(st.blur, BlurMaskFilter.Blur.NORMAL)
            } else {
                null
            }
            canvas.drawOval(RectF(bx, by, bx + bw, by + bh), ovalPaint)
        }

        val upperText = b.translated.uppercase()
        val darkBg = isColorDark(bgColor)
        val textColor = if (darkBg) Color.WHITE else Color.BLACK
        val outlineColor = if (darkBg) Color.BLACK else Color.WHITE

        // Preset huruf manhwa: x1,08 dan jarak baris 1,28 (manga 1,15).
        val faktorBaris = if (manhwa) 1.28f else 1.15f
        var fontSize = max(12f, min(min(bw / 4.8f, bh / 2.2f), 42f)) * (st.fontScale / 100f) *
            if (manhwa) 1.08f else 1f
        var lines = emptyList<String>()
        while (fontSize >= 10f) {
            textFillPaint.textSize = fontSize
            lines = wrapText(textFillPaint, upperText, bw * 0.88f)
            if (lines.size * (fontSize * faktorBaris) <= bh * 0.9f) break
            fontSize -= 1f
        }

        textFillPaint.textSize = fontSize
        textFillPaint.color = textColor
        textStrokePaint.textSize = fontSize
        textStrokePaint.color = outlineColor
        textStrokePaint.strokeWidth = max(2f, fontSize * 0.14f)

        val lineHeight = fontSize * faktorBaris
        val totalH = lines.size * lineHeight
        val startY = by + (bh - totalH) / 2f + lineHeight / 2f - (textFillPaint.descent() + textFillPaint.ascent()) / 2f

        lines.forEachIndexed { i, line ->
            val tx = bx + bw / 2f
            val ty = startY + i * lineHeight
            if (st.outline) {
                canvas.drawText(line, tx, ty, textStrokePaint)
            }
            canvas.drawText(line, tx, ty, textFillPaint)
        }

        if (putar != 0f) {
            canvas.restore()
        }

        if (showGuides) {
            val isSel = idx == selectedIdx
            val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = if (isSel) Color.parseColor("#3B82F6") else Color.argb(130, 59, 130, 246)
                strokeWidth = if (isSel) 3f else 2f
                pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
            }
            canvas.drawRect(b.x, b.y, b.x + b.w, b.y + b.h, guidePaint)

            val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isSel) Color.parseColor("#3B82F6") else Color.parseColor("#64748B")
            }
            val handleSize = if (isSel) 26f else 20f
            canvas.drawRect(
                b.x + b.w - handleSize,
                b.y + b.h - handleSize,
                b.x + b.w,
                b.y + b.h,
                handlePaint
            )
        }
    }

    if (eraserPreview != null) {
        val (pos, brushSize) = eraserPreview
        val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#BC3B2A")
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
        canvas.drawCircle(pos.x, pos.y, brushSize / 2f, cursorPaint)
    }
}

@Composable
fun InteractiveComicCanvas(
    page: ComicPage,
    globalStyle: BubbleStyle,
    selectedIdx: Int,
    showGuides: Boolean,
    eraserMode: Boolean,
    brushSize: Float,
    onSelectBubble: (Int) -> Unit,
    onUpdateBubble: (Int, DialogBubble) -> Unit,
    onAddStroke: (BrushStroke) -> Unit,
    manhwa: Boolean = false
) {
    val imgW = page.bitmap.width.toFloat()
    val imgH = page.bitmap.height.toFloat()

    val appContext = LocalContext.current
    val currentPage by rememberUpdatedState(page)
    val currentEraserMode by rememberUpdatedState(eraserMode)
    val currentBrushSize by rememberUpdatedState(brushSize)
    val currentOnSelectBubble by rememberUpdatedState(onSelectBubble)
    val currentOnUpdateBubble by rememberUpdatedState(onUpdateBubble)
    val currentOnAddStroke by rememberUpdatedState(onAddStroke)

    var liveBubbleIdx by remember { mutableIntStateOf(-1) }
    var liveBubble by remember { mutableStateOf<DialogBubble?>(null) }
    var activeStroke by remember { mutableStateOf<BrushStroke?>(null) }
    var pointerPos by remember { mutableStateOf<Offset?>(null) }

    var zoomScale by remember(page.bitmap) { mutableFloatStateOf(1f) }
    var viewOffset by remember(page.bitmap) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    // Kedudukan halaman di layar: skala selebar layar dikali zoom, digeser
    // oleh viewOffset, lalu dijepit supaya halaman tidak lari keluar layar
    // (halaman yang lebih kecil dari layar otomatis tampil di tengah).
    fun jepitOffset(lebar: Float, tinggi: Float): Offset {
        val s = lebar / imgW * zoomScale
        val sw = imgW * s
        val sh = imgH * s
        val ox = if (sw <= lebar) (lebar - sw) / 2f else viewOffset.x.coerceIn(lebar - sw, 0f)
        val oy = if (sh <= tinggi) (tinggi - sh) / 2f else viewOffset.y.coerceIn(tinggi - sh, 0f)
        return Offset(ox, oy)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(page.bitmap) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val baseScale = size.width / imgW * zoomScale
                        val effAwal = jepitOffset(size.width.toFloat(), size.height.toFloat())
                        val startIx = (firstDown.position.x - effAwal.x) / baseScale
                        val startIy = (firstDown.position.y - effAwal.y) / baseScale

                        var mode = "none"
                        var targetIdx = -1
                        var initialBubble: DialogBubble? = null
                        var totalMoved = 0f

                        var batangMax = 0f
                        var batangThumb = 0f
                        val contentH = imgH * baseScale
                        batangMax = max(0f, contentH - size.height.toFloat())
                        batangThumb = max(48.dp.toPx(), if (contentH > 0f) size.height.toFloat() * (size.height.toFloat() / contentH) else 0f)
                        var batangXMax = 0f
                        var batangXThumb = 0f
                        val contentW = imgW * baseScale
                        batangXMax = max(0f, contentW - size.width.toFloat())
                        batangXThumb = max(48.dp.toPx(), if (contentW > 0f) size.width.toFloat() * (size.width.toFloat() / contentW) else 0f)
                        if (!currentEraserMode && batangMax > 0f && firstDown.position.x >= size.width - 30.dp.toPx()) {
                            mode = "batang"
                            val fracB = ((firstDown.position.y - batangThumb / 2f) / max(1f, size.height.toFloat() - batangThumb)).coerceIn(0f, 1f)
                            viewOffset = Offset(viewOffset.x, -fracB * batangMax)
                        } else if (!currentEraserMode && batangXMax > 0f && firstDown.position.y <= 30.dp.toPx()) {
                            mode = "batangX"
                            val fracX = ((firstDown.position.x - batangXThumb / 2f) / max(1f, size.width.toFloat() - batangXThumb)).coerceIn(0f, 1f)
                            viewOffset = Offset(-fracX * batangXMax, viewOffset.y)
                        } else if (currentEraserMode) {
                            mode = "erase"
                            pointerPos = Offset(startIx, startIy)
                            val c = sampleBubbleColor(
                                currentPage.bitmap,
                                startIx - currentBrushSize / 2f,
                                startIy - currentBrushSize / 2f,
                                currentBrushSize,
                                currentBrushSize,
                                "#FFFFFF"
                            )
                            activeStroke = BrushStroke(listOf(startIx to startIy), currentBrushSize, c)
                        } else {
                            val handleTol = max(36f, 54f / baseScale)
                            val bubbles = currentPage.bubbles

                            for (i in bubbles.indices.reversed()) {
                                val b = bubbles[i]
                                if (startIx in (b.x + b.w - handleTol)..(b.x + b.w + handleTol * 0.5f) &&
                                    startIy in (b.y + b.h - handleTol)..(b.y + b.h + handleTol * 0.5f)
                                ) {
                                    targetIdx = i
                                    initialBubble = b
                                    mode = "resize"
                                    break
                                }
                                if (startIx in b.x..(b.x + b.w) && startIy in b.y..(b.y + b.h)) {
                                    targetIdx = i
                                    initialBubble = b
                                    mode = "move"
                                    break
                                }
                            }

                            if (targetIdx >= 0 && initialBubble != null) {
                                currentOnSelectBubble(targetIdx)
                                liveBubbleIdx = targetIdx
                                liveBubble = initialBubble
                            } else {
                                mode = "geser"
                            }
                        }

                        var cumDx = 0f
                        var cumDy = 0f

                        while (true) {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.filter { it.pressed }
                            if (activePointers.isEmpty()) break

                            if (activePointers.size >= 2 && mode != "batang" && mode != "batangX") {
                                if (mode == "move" || mode == "resize") {
                                    liveBubble?.let { if (liveBubbleIdx >= 0) currentOnUpdateBubble(liveBubbleIdx, it) }
                                    liveBubbleIdx = -1
                                    liveBubble = null
                                }
                                activeStroke = null
                                pointerPos = null
                                mode = "zoom"

                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                zoomScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                                viewOffset = Offset(viewOffset.x + panChange.x, viewOffset.y + panChange.y)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            val change = activePointers.first()
                            val delta = change.position - change.previousPosition
                            if (delta != Offset.Zero) {
                                totalMoved += abs(delta.x) + abs(delta.y)
                                change.consume()

                                val dxImg = delta.x / baseScale
                                val dyImg = delta.y / baseScale
                                cumDx += dxImg
                                cumDy += dyImg

                                when (mode) {
                                    "batang" -> {
                                        val fracB = ((change.position.y - batangThumb / 2f) / max(1f, size.height.toFloat() - batangThumb)).coerceIn(0f, 1f)
                                        viewOffset = Offset(viewOffset.x, -fracB * batangMax)
                                    }
                                    "batangX" -> {
                                        val fracX = ((change.position.x - batangXThumb / 2f) / max(1f, size.width.toFloat() - batangXThumb)).coerceIn(0f, 1f)
                                        viewOffset = Offset(-fracX * batangXMax, viewOffset.y)
                                    }
                                    "erase" -> {
                                        val cur = pointerPos ?: Offset(startIx, startIy)
                                        val next = Offset(cur.x + dxImg, cur.y + dyImg)
                                        pointerPos = next
                                        activeStroke?.let {
                                            activeStroke = it.copy(points = it.points + (next.x to next.y))
                                        }
                                    }
                                    "move" -> {
                                        initialBubble?.let { initB ->
                                            liveBubble = initB.copy(
                                                x = (initB.x + cumDx).coerceIn(0f, max(0f, imgW - initB.w)),
                                                y = (initB.y + cumDy).coerceIn(0f, max(0f, imgH - initB.h))
                                            )
                                        }
                                    }
                                    "resize" -> {
                                        initialBubble?.let { initB ->
                                            liveBubble = initB.copy(
                                                w = max(36f, initB.w + cumDx),
                                                h = max(28f, initB.h + cumDy)
                                            )
                                        }
                                    }
                                    "geser" -> {
                                        viewOffset = Offset(viewOffset.x + delta.x, viewOffset.y + delta.y)
                                    }
                                }
                            }
                        }

                        when (mode) {
                            "erase" -> {
                                activeStroke?.let { currentOnAddStroke(it) }
                                activeStroke = null
                                pointerPos = null
                            }
                            "move", "resize" -> {
                                liveBubble?.let { finalB ->
                                    if (liveBubbleIdx >= 0 && totalMoved > 2f) {
                                        currentOnUpdateBubble(liveBubbleIdx, finalB)
                                    }
                                }
                                liveBubbleIdx = -1
                                liveBubble = null
                            }
                            "geser" -> {
                                if (totalMoved < 10f) {
                                    currentOnSelectBubble(-1)
                                }
                            }
                        }
                    }
                }
        ) {
            val scale = size.width / imgW * zoomScale
            val effGambar = jepitOffset(size.width, size.height)
            val overridePair = if (liveBubbleIdx >= 0 && liveBubble != null) {
                liveBubbleIdx to liveBubble!!
            } else {
                null
            }
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.save()
                canvas.nativeCanvas.translate(effGambar.x, effGambar.y)
                canvas.nativeCanvas.scale(scale, scale)
                renderPageToAndroidCanvas(
                    canvas = canvas.nativeCanvas,
                    context = appContext,
                    page = page,
                    globalStyle = globalStyle,
                    selectedIdx = selectedIdx,
                    showGuides = showGuides,
                    activeStroke = activeStroke,
                    eraserPreview = if (eraserMode && pointerPos != null) pointerPos!! to brushSize else null,
                    overrideBubble = overridePair,
                    manhwa = manhwa
                )
                canvas.nativeCanvas.restore()
            }
        }

        if (boxSize.width > 0 && boxSize.height > 0) {
            val boxW = boxSize.width.toFloat()
            val boxH = boxSize.height.toFloat()
            val contentH = imgH * (boxW / imgW * zoomScale)
            val maxScrollBar = max(0f, contentH - boxH)
            if (maxScrollBar > 0f) {
                val effBar = jepitOffset(boxW, boxH)
                val density = LocalDensity.current
                val thumbHPx = max(with(density) { 48.dp.toPx() }, boxH * (boxH / contentH))
                val topPx = ((-effBar.y) / maxScrollBar).coerceIn(0f, 1f) * (boxH - thumbHPx)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 3.dp, top = with(density) { topPx.toDp() })
                        .width(6.dp)
                        .height(with(density) { thumbHPx.toDp() })
                        .background(androidx.compose.ui.graphics.Color(0x8C1F2430), RoundedCornerShape(3.dp))
                )
            }
            val contentWBar = imgW * (boxW / imgW * zoomScale)
            val maxScrollXBar = max(0f, contentWBar - boxW)
            if (maxScrollXBar > 0f) {
                val effBarX = jepitOffset(boxW, boxH)
                val densityX = LocalDensity.current
                val thumbWPx = max(with(densityX) { 48.dp.toPx() }, boxW * (boxW / contentWBar))
                val leftPx = ((-effBarX.x) / maxScrollXBar).coerceIn(0f, 1f) * (boxW - thumbWPx)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = with(densityX) { leftPx.toDp() }, top = 3.dp)
                        .width(with(densityX) { thumbWPx.toDp() })
                        .height(6.dp)
                        .background(androidx.compose.ui.graphics.Color(0x8C1F2430), RoundedCornerShape(3.dp))
                )
            }
        }

        if (zoomScale > 1.05f) {
            Surface(
                onClick = {
                    zoomScale = 1f
                    viewOffset = Offset.Zero
                },
                shape = RoundedCornerShape(20.dp),
                color = androidx.compose.ui.graphics.Color(0xCC20242E),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Text(
                    text = "Reset Zoom (${(zoomScale * 100).toInt()}%)",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
