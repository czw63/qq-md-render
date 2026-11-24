package com.example.qqmd

import android.content.Context
import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.util.LruCache
import android.widget.TextView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tables.TableTheme
import io.noties.markwon.ext.tasklist.TaskListPlugin
import java.util.regex.Pattern

private val MD_RE: Pattern = Pattern.compile(
    "(\\*\\*|~~|```|\\]\\(|^#{1,6} |^\\s*[-*+]\\s|^> |\\|\\s*:?-{3,})",
    Pattern.MULTILINE
)

class MdMark : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint?) {
        // marker only
    }
}

object MdRender {

    private val cache = LruCache<String, Spanned>(64)

    @Volatile
    private var markwon: Markwon? = null

    @Volatile
    private var markwonFg: Int = Int.MIN_VALUE

    fun looksLikeMarkdown(s: CharSequence): Boolean {
        if (s.length < 8 || s.length > 8000) return false
        return MD_RE.matcher(s).find()
    }

    private val styled: MutableSet<TextView> =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<TextView, Boolean>())

    fun styleTextView(tv: TextView) {
        try {
            if (!styled.add(tv)) return
            tv.setLineSpacing(0f, 1f)
        } catch (ignored: Throwable) {
        }
    }

    fun render(tv: TextView, raw: CharSequence): CharSequence? {
        val ctx: Context = tv.context ?: return null
        val fg = tv.currentTextColor
        val key = "$fg|$raw"
        cache.get(key)?.let { return SpannableStringBuilder(it) }

        val md = markwon(ctx, fg) ?: return null
        return try {
            val spanned = md.toMarkdown(convertTables(raw.toString()))
            val sb = if (spanned is SpannableStringBuilder) spanned else SpannableStringBuilder(spanned)
            sb.setSpan(MdMark(), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
                            .codeTextColor(link)
                            .codeBackgroundColor(Color.argb(0x26, 0xFF, 0xFF, 0xFF))
                            .codeBlockTextColor(fg)
                            .codeBlockBackgroundColor(Color.argb(0x22, 0xFF, 0xFF, 0xFF))
                            .codeBlockMargin(px(6))
                            .blockMargin(px(3))
                            .blockQuoteColor(Color.argb(0x55, 0xFF, 0xFF, 0xFF))
                            .blockQuoteWidth(px(3))
                            .listItemColor(fg)
                            .bulletWidth(px(4))
                            .bulletListItemStrokeWidth(px(2))
                            .thematicBreakColor(Color.argb(0x40, 0xFF, 0xFF, 0xFF))
                            .thematicBreakHeight(px(1))
                            .headingBreakHeight(0)
                    }
                })
                .usePlugin(StrikethroughPlugin.create())
                .usePlugin(TablePlugin.create(tableTheme(ctx)))
                .usePlugin(TaskListPlugin.create(ctx))
                .build()
        } catch (t: Throwable) {
            null
        }
        markwon = built
        markwonFg = fg
        return built
    }

    private fun tableTheme(ctx: Context): TableTheme {
        val d = ctx.resources.displayMetrics.density
        val px = { v: Int -> (v * d).toInt() }
        return TableTheme.create(ctx).asBuilder()
            .tableCellPadding(px(6))
            .tableBorderColor(Color.argb(0x3D, 0xFF, 0xFF, 0xFF))
            .tableBorderWidth(px(1))
            .tableHeaderRowBackgroundColor(Color.argb(0x14, 0xFF, 0xFF, 0xFF))
            .tableOddRowBackgroundColor(Color.TRANSPARENT)
            .tableEvenRowBackgroundColor(Color.argb(0x0A, 0xFF, 0xFF, 0xFF))
            .build()
    }

    private fun linkColor(fg: Int): Int {
        val lum = (Color.red(fg) * 299 + Color.green(fg) * 587 + Color.blue(fg) * 114) / 1000
        return if (lum > 140) Color.parseColor("#C62828") else Color.parseColor("#FF8A80")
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

    private fun dispWidth(s: String): Int {
        var w = 0
        for (ch in s) {
            w += if (ch.code > 0x2E80) 2 else 1
        }
        return w
    }

    private fun padTo(s: String, w: Int, align: Char): String {
        val d = w - dispWidth(s)
        if (d <= 0) return s
        return when (align) {
            'r' -> " ".repeat(d) + s
            'c' -> {
                val l = d / 2
                " ".repeat(l) + s + " ".repeat(d - l)
            }
            else -> s + " ".repeat(d)
        }
    }

    private fun convertTables(src: String): String {
        if (!src.contains("|")) return src
        val lines = src.split('\n')
        if (lines.size < 2) return src
        val out = StringBuilder()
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
                    out.append(asciiTable(block)).append('\n')
                    i = j
                    continue
                }
            }
            out.append(lines[i]).append('\n')
            i++
        }
        return out.toString()
    }

    private fun asciiTable(block: List<String>): String {
        val rows = block.map { cellsOf(it) }
        val sep = rows.getOrNull(1)
        val aligns = sep?.map { alignOf(it) } ?: emptyList()
        val n = rows.maxOfOrNull { it.size } ?: return block.joinToString("\n")
        val widths = IntArray(n) { 0 }
        for (r in rows) {
            for (idx in r.indices) {
                widths[idx] = maxOf(widths[idx], dispWidth(r[idx]))
            }
        }

        fun rule(left: String, mid: String, right: String): String {
            val sb = StringBuilder(left)
            for (idx in 0 until n) {
                sb.append("-".repeat(widths[idx] + 2))
                sb.append(if (idx == n - 1) right else mid)
            }
            return sb.toString()
        }

        fun rowLine(r: List<String>): String {
            val sb = StringBuilder("|")
            for (idx in 0 until n) {
                val cell = r.getOrElse(idx) { "" }
                sb.append(' ').append(padTo(cell, widths[idx], aligns.getOrElse(idx) { 'l' })).append(' ')
                sb.append('|')
            }
            return sb.toString()
        }

        val sb = StringBuilder()
        sb.append("```\n")
        sb.append(rule("+", "+", "+")).append('\n')
        for ((idx, r) in rows.withIndex()) {
            if (idx == 1 && sep != null) {
                sb.append(rule("+", "+", "+")).append('\n')
                continue
            }
            sb.append(rowLine(r)).append('\n')
        }
        sb.append(rule("+", "+", "+"))
        sb.append("\n```")
        return sb.toString()
    }

}
