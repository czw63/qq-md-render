package com.example.qqmd

import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.util.Log
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.util.Collections
import java.util.WeakHashMap

private const val TAG = "MD"
private const val CLS_AIO = "com.tencent.qqnt.aio.widget.AIOMsgTextView"
private const val CLS_MDTV = "com.tencent.android.androidbypass.MarkdownTextView"

class MModule : XposedModule() {

    private val pending: MutableMap<TextView, CharSequence> =
        Collections.synchronizedMap(WeakHashMap<TextView, CharSequence>())

    @Volatile
    private var installed = false

    override fun onPackageReady(param: PackageReadyParam) {
        if (param.packageName != "com.tencent.mobileqq") return
        if (installed) return
        installed = true
        log(Log.INFO, TAG, "ready ${param.packageName}")
        try {
            val methods = TextView::class.java.declaredMethods.filter { it.name == "setText" }
            for (m in methods) {
                hook(m).intercept { chain -> handle(chain) }
            }
            log(Log.INFO, TAG, "hooked ${methods.size} setText overloads")
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "hook failed: $t")
        }
    }

    private fun handle(chain: XposedInterface.Chain): Any? {
        val tv = chain.thisObject as? TextView ?: return chain.proceed()
        val cls = tv.javaClass.name
        if (cls != CLS_AIO && cls != CLS_MDTV) return chain.proceed()

        val args = chain.args
        val raw = args.getOrNull(0) as? CharSequence ?: return chain.proceed()
        if (raw is Spanned && hasMark(raw)) return chain.proceed()

        if (cls == CLS_AIO) {
            if (!MdRender.looksLikeMarkdown(raw)) return chain.proceed()
            val styled = MdRender.render(tv, raw) ?: return chain.proceed()
            pending[tv] = styled
            val newArgs = arrayOf<Any?>(styled, *args.drop(1).toTypedArray())
            val result = chain.proceed(newArgs)
            MdRender.styleTextView(tv)
            fixUp(tv)
            return result
        }

        pending[tv] = raw
        val result = chain.proceed()
        if (!hasMark(tv.text)) {
            val src = pending[tv]
            if (src != null && MdRender.looksLikeMarkdown(src)) {
                val styled = MdRender.render(tv, src)
                if (styled != null) {
                    try {
                        MdRender.styleTextView(tv)
                        tv.setText(styled, TextView.BufferType.SPANNABLE)
                    } catch (ignored: Throwable) {
                    }
                }
            }
        }
        fixUp(tv)
        return result
    }

    private fun fixUp(tv: TextView) {
        val t = tv.text ?: return
        if (t is Spanned && t.getSpans(0, t.length, CodeClickSpan::class.java).isNotEmpty()) {
            try {
                if (tv.movementMethod !is LinkMovementMethod) {
                    tv.movementMethod = LinkMovementMethod.getInstance()
                }
            } catch (ignored: Throwable) {
            }
        }
    }

    private fun hasMark(t: CharSequence?): Boolean {
        if (t !is Spanned) return false
        return t.getSpans(0, t.length, MdMark::class.java).isNotEmpty()
    }
}
