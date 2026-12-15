package com.example.qqmd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.ImageSpan
import android.util.LruCache
import android.widget.TextView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import java.util.regex.Pattern

private val MD_RE: Pattern = Pattern.compile(
    "(\\*\\*|~~|```|\\]\\(|^#{1,6} |^\\s*[-*+]\\s|^> |\\|\\s*:?-{3,})",
    Pattern.MULTILINE
)

private const val PH = '\uFFFC'

class MdMark : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint?) {
        // marker only
    }
}

object MdRender {

    private val cache = LruCache<String, Spanned>(64)
    private val tableCache = LruCache<String, Bitmap>(16)

    @Volatile
    private var markwon: Markwon? = null

    @Volatile
    private var markwonFg: Int = Int.MIN_VALUE

    private val styled: MutableSet<TextView> =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<TextView, Boolean>())

    fun styleTextView(tv: TextView) {
        try {
            if (!styled.add(tv)) return
            tv.setLineSpacing(0f, 1f)
        } catch (ignored: Throwable) {
        }
    }

    fun looksLikeMarkdown(s: CharSequence): Boolean {
        if (s.length < 8 || s.length > 8000) return false
        return MD_RE.matcher(s).find()
    }

    fun render(tv: TextView, raw: CharSequence): CharSequence? {
        val ctx: Context = tv.context ?: return null
        val fg = tv.currentTextColor
        val key = "$fg|$raw"
        cache.get(key)?.let { return SpannableStringBuilder(it) }

        val md = markwon(ctx, fg) ?: return null
        return try {
            val prepared = prepareTables(tv, raw.toString(), fg)
            val srcText = convertTasks(prepared.first)
            if (prepared.second.isEmpty()) {
                val spanned = md.toMarkdown(srcText)
                val sb = if (spanned is SpannableStringBuilder) spanned else SpannableStringBuilder(spanned)
                sb.setSpan(MdMark(), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                attachCodeClick(sb)
                replaceInlineCode(sb, fg)
                cache.put(key, SpannableStringBuilder(sb))
                return sb
            }

            val spanned = md.toMarkdown(srcText)
            val sb = if (spanned is Spannable) spanned else SpannableStringBuilder(spanned)
            var ti = 0
            var i = 0
            while (i < sb.length) {
                if (sb[i] == PH && ti < prepared.second.size) {
                    sb.setSpan(
                        ImageSpan(ctx, prepared.second[ti]), i, i + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    ti++
                }
                i++
            }
            sb.setSpan(MdMark(), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            attachCodeClick(sb)
            replaceInlineCode(sb, fg)
            cache.put(key, SpannableStringBuilder(sb))
            sb
        } catch (t: Throwable) {
            null
        }
    }

    private fun markwon(ctx: Context, fg: Int): Markwon? {
        markwon?.let { if (markwonFg == fg) return it }
        val d = ctx.resources.displayMetrics.density
        val px = { v: Int -> (v * d).toInt() }

        val built = try {
            Markwon.builder(ctx)
                .usePlugin(object : AbstractMarkwonPlugin() {
                    override fun configureTheme(builder: MarkwonTheme.Builder) {
                        val link = linkColor(fg)
                        builder.linkColor(link)
                            .isLinkUnderlined(true)
                            .codeTextColor(fg)
                            .codeBackgroundColor(Color.argb(0x26, 0xFF, 0xFF, 0xFF))
                            .codeBlockTextColor(fg)
                            .codeBlockBackgroundColor(Color.argb(0x22, 0xFF, 0xFF, 0xFF))
                            .codeBlockMargin(px(6))
                            .blockMargin(px(10))
                            .blockQuoteColor(Color.argb(0x55, 0xFF, 0xFF, 0xFF))
                            .blockQuoteWidth(px(8))
                            .listItemColor(fg)
                            .bulletWidth(px(8))
                            .bulletListItemStrokeWidth(px(2))
                            .thematicBreakColor(Color.argb(0x40, 0xFF, 0xFF, 0xFF))
                            .thematicBreakHeight(px(1))
                            .headingBreakHeight(0)
                    }
                })
                .usePlugin(StrikethroughPlugin.create())
                .build()
        } catch (t: Throwable) {
            null
        }
        markwon = built
        markwonFg = fg
        return built
    }

    private fun linkColor(fg: Int): Int {
        val lum = (Color.red(fg) * 299 + Color.green(fg) * 587 + Color.blue(fg) * 114) / 1000
        return if (lum > 140) Color.parseColor("#C62828") else Color.parseColor("#FF8A80")
    }

    private val TASK_RE = Regex("(?m)^(\\s*)[-*+]\\s+\\[(x|X| )\\]\\s+")

    private fun convertTasks(src: String): String {
        if (!src.contains("[")) return src
        return TASK_RE.replace(src) { m ->
            val indent = m.groupValues[1]
            val checked = m.groupValues[2].isNotEmpty() && m.groupValues[2] != " "
            indent + "- " + (if (checked) "\u2713  " else "\u25CB  ")
        }
    }

    private fun attachCodeClick(sb: Spannable) {
        try {
            val spans = sb.getSpans(0, sb.length, Any::class.java)
            for (sp in spans) {
                if (!sp.javaClass.name.endsWith("CodeBlockSpan")) continue
                val st = sb.getSpanStart(sp)
                val en = sb.getSpanEnd(sp)
                if (st < 0 || en <= st) continue
                val code = sb.subSequence(st, en).toString().trim('\n')
                if (code.isEmpty()) continue
                sb.setSpan(
                    CodeClickSpan(code), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        } catch (ignored: Throwable) {
        }
    }

    /**
     * Markwon draws inline code with a ReplacementSpan; QQ's AIOMsgTextView does not paint
     * such spans, which leaves the text between backticks blank. Swap them for ordinary
     * spans so the text renders like body text with a mono font and a faint background.
     */
    private fun replaceInlineCode(sb: Spannable, fg: Int) {
        try {
            val spans = sb.getSpans(0, sb.length, Any::class.java)
            for (sp in spans) {
                val name = sp.javaClass.name
                if (!name.endsWith("CodeSpan")) continue
                val st = sb.getSpanStart(sp)
                val en = sb.getSpanEnd(sp)
                if (st < 0 || en <= st) continue
                sb.removeSpan(sp)
                val bg = if (isLightColor(fg)) {
                    Color.argb(0x1A, 0x00, 0x00, 0x00)
                } else {
                    Color.argb(0x26, 0xFF, 0xFF, 0xFF)
                }
                sb.setSpan(
                    android.text.style.TypefaceSpan("monospace"), st, en,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sb.setSpan(
                    android.text.style.BackgroundColorSpan(bg), st, en,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sb.setSpan(
                    android.text.style.ForegroundColorSpan(fg), st, en,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        } catch (ignored: Throwable) {
        }
    }

    private fun isLightColor(fg: Int): Boolean {
        val lum = (Color.red(fg) * 299 + Color.green(fg) * 587 + Color.blue(fg) * 114) / 1000
        return lum > 140
    }

    private fun isTableLine(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty() || !t.contains("|")) return false
        return t.startsWith("|") || t.endsWith("|") || t.count { it == '|' } >= 2
    }

    private fun isSepLine(s: String): Boolean {
        val t = s.trim()
        if (t.length < 3 || !t.contains("-")) return false
        return Regex("^\\|?(\\s*:?-{2,}:?\\s*\\|)*(\\s*:?-{2,}:?\\s*)?\\|?$").matches(t)
    }

    private fun cellsOf(line: String): List<String> {
        var t = line.trim()
        if (t.startsWith("|")) t = t.substring(1)
        if (t.endsWith("|")) t = t.substring(0, t.length - 1)
        return t.split("|").map { it.trim() }
    }

    private fun alignOf(cell: String): Char {
        val l = cell.startsWith(":")
        val r = cell.endsWith(":")
        return when {
            l && r -> 'c'
            r -> 'r'
            else -> 'l'
        }
    }

    private fun prepareTables(tv: TextView, src: String, fg: Int): Pair<String, List<Bitmap>> {
        if (!src.contains("|")) return src to emptyList()
        val lines = src.split('\n')
        if (lines.size < 2) return src to emptyList()
        val out = StringBuilder()
        val bitmaps = ArrayList<Bitmap>()
        var i = 0
        while (i < lines.size) {
            if (isTableLine(lines[i]) && i + 1 < lines.size && isSepLine(lines[i + 1])) {
                val block = ArrayList<String>()
                var j = i
                while (j < lines.size && isTableLine(lines[j])) {
                    block.add(lines[j])
                    j++
                }
                if (block.size >= 2) {
                    val rawRows = block.map { cellsOf(it) }
                    val sepRow = if (block.size > 1 && isSepLine(block[1])) rawRows[1] else null
                    val aligns = sepRow?.map { alignOf(it) } ?: emptyList()
                    val rows = if (sepRow != null) {
                        rawRows.filterIndexed { idx, _ -> idx != 1 }
                    } else {
                        rawRows
                    }
                    val bmp = tableBitmap(tv, rows, aligns, fg)
                    if (bmp != null) {
                        bitmaps.add(bmp)
                        out.append(PH).append('\n')
                        i = j
                        continue
                    }
                }
            }
            out.append(lines[i]).append('\n')
            i++
        }
        return out.toString() to bitmaps
    }

    private fun tableBitmap(
        tv: TextView,
        rows: List<List<String>>,
        aligns: List<Char>,
        fg: Int
    ): Bitmap? {
        return try {
            val d = tv.resources.displayMetrics.density
            val padX = (10 * d).toInt()
            val padY = (7 * d).toInt()
            val textSize = tv.textSize
            val lineH = (textSize * 1.7f).toInt()
            val tp = TextPaint(tv.paint)
            tp.color = fg
            tp.isAntiAlias = true

            val n = rows.maxOf { it.size }
            if (n <= 0) return null
            val colW = IntArray(n)
            val textW = Array(rows.size) { IntArray(n) }
            for (r in rows.indices) {
                for (c in 0 until n) {
                    val s = rows[r].getOrElse(c) { "" }
                    textW[r][c] = tp.measureText(s).toInt()
                    colW[c] = maxOf(colW[c], textW[r][c])
                }
            }
            for (c in 0 until n) colW[c] += padX * 2

            val totalW = colW.sum()
            val totalH = rows.size * lineH + padY * 2

            val bmp = Bitmap.createBitmap(
                maxOf(totalW, 1), maxOf(totalH, 1), Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bmp)
            val radius = 8 * d

            val bg = Paint()
            bg.color = Color.argb(0x22, 0xFF, 0xFF, 0xFF)
            bg.isAntiAlias = true
            canvas.drawRoundRect(
                0f, 0f, totalW.toFloat(), totalH.toFloat(), radius, radius, bg
            )

            val line = Paint()
            line.color = Color.argb(0x30, 0xFF, 0xFF, 0xFF)
            line.strokeWidth = 1f
            line.isAntiAlias = true

            val headerBottom = (padY + lineH).toFloat()
            canvas.drawLine(0f, headerBottom, totalW.toFloat(), headerBottom, line)

            var cx = 0f
            for (c in 0 until n - 1) {
                cx += colW[c]
                canvas.drawLine(cx, 0f, cx, totalH.toFloat(), line)
            }

            for (r in rows.indices) {
                val ftp = TextPaint(tp)
                if (r == 0) ftp.isFakeBoldText = true
                var x = 0
                for (c in 0 until n) {
                    val s = rows[r].getOrElse(c) { "" }
                    val w = textW[r][c]
                    val align = aligns.getOrElse(c) { 'l' }
                    val tx = when (align) {
                        'r' -> x + colW[c] - padX - w
                        'c' -> x + (colW[c] - w) / 2
                        else -> x + padX
                    }
                    val baseline = padY + r * lineH + (lineH + textSize * 0.72f) / 2f
                    canvas.drawText(s, tx.toFloat(), baseline, ftp)
                    x += colW[c]
                }
            }

            val maxW = (tv.resources.displayMetrics.widthPixels * 0.72f).toInt()
            if (totalW > maxW && maxW > 0) {
                val scaledH = (totalH.toFloat() * maxW / totalW).toInt()
                Bitmap.createScaledBitmap(bmp, maxW, scaledH, true)
            } else {
                bmp
            }
        } catch (t: Throwable) {
            null
        }
    }
}
