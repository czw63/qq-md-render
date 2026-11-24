package com.example.qqmd

import android.text.Spanned
import android.util.Log
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

private const val TAG = "MD"
private const val CLS_AIO = "com.tencent.qqnt.aio.widget.AIOMsgTextView"
private const val CLS_MDTV = "com.tencent.android.androidbypass.MarkdownTextView"

class MModule : XposedModule() {

    override fun onPackageReady(param: PackageReadyParam) {
        if (param.packageName != "com.tencent.mobileqq") return
        log(Log.INFO, TAG, "ready ${param.packageName}")

        try {
            val methods = TextView::class.java.declaredMethods.filter { it.name == "setText" }
            methods.forEach { m ->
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
        if (args.isEmpty()) return chain.proceed()
        val raw = args[0] as? CharSequence ?: return chain.proceed()
        if (raw is Spanned && raw.getSpans(0, raw.length, MdMark::class.java).isNotEmpty()) {
            return chain.proceed()
        }
        if (!MdRender.looksLikeMarkdown(raw)) return chain.proceed()

        val styled = MdRender.render(tv, raw) ?: return chain.proceed()
        val newArgs = args.copyOf()
        newArgs[0] = styled
        log(Log.INFO, TAG, "rendered cls=$cls len=${raw.length}")
        return chain.proceed(newArgs)
    }
}
