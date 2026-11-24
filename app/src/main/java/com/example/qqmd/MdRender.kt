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
import io.noties.markwon.ext.tasklist.TaskListPlugin
import java.util.regex.Pattern

private val MD_RE: Pattern = Pattern.compile(
    "(\\*\\*|~~|```|\\]\\(|^#{1,6} |^\\s*[-*+]\\s|^> )",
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
        if (s.length < 8 || s.length > 4000) return false
        return MD_RE.matcher(s).find()
    }

    fun render(tv: TextView, raw: CharSequence): CharSequence? {
        val ctx: Context = tv.context ?: return null
        val fg = tv.currentTextColor
        val key = "$fg|$raw"
        cache.get(key)?.let { return SpannableStringBuilder(it) }

        val md = markwon(ctx, fg) ?: return null
        return try {
            val spanned = md.toMarkdown(raw.toString())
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
        val built = try {
            Markwon.builder(ctx)
                .usePlugin(object : AbstractMarkwonPlugin() {
                    override fun configureTheme(builder: MarkwonTheme.Builder) {
                        val link = linkColor(fg)
                        builder.linkColor(link)
                            .codeTextColor(link)
                            .codeBackgroundColor(codeBg())
                            .codeBlockTextColor(fg)
                            .codeBlockBackgroundColor(codeBg())
                    }
                })
                .usePlugin(StrikethroughPlugin.create())
                .usePlugin(TablePlugin.create(ctx))
                .usePlugin(TaskListPlugin.create(ctx))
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
        return if (lum > 140) Color.parseColor("#1565C0") else Color.parseColor("#64B5F6")
    }

    private fun codeBg(): Int = Color.argb(0x22, 0x80, 0x80, 0x80)
}
