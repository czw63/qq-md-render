package com.example.qqmd

import android.text.Spanned
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "MD_PROBE"

class MainHook : IXposedHookLoadPackage {

    private val perClass = ConcurrentHashMap<String, AtomicInteger>()
    private val total = AtomicInteger(0)

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mobileqq") return
        XposedBridge.log("$TAG init process=${lpparam.processName}")

        try {
            XposedBridge.hookAllMethods(TextView::class.java, "setText", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (total.get() > 400) return
                    val tv = param.thisObject as? TextView ?: return
                    val text = tv.text ?: return
                    val s = text.toString()
                    if (s.length < 12) return

                    val cls = tv.javaClass.name
                    val counter = perClass.getOrPut(cls) { AtomicInteger(0) }
                    if (counter.get() >= 6) return
                    counter.incrementAndGet()
                    total.incrementAndGet()

                    val ctxName = try { tv.context?.javaClass?.name } catch (t: Throwable) { "?" }
                    val parentName = try { tv.parent?.javaClass?.name } catch (t: Throwable) { "?" }
                    val spanInfo = if (text is Spanned) {
                        val spans = text.getSpans(0, text.length, Any::class.java)
                        "n=${spans.size}:${spans.take(3).joinToString(",") { it.javaClass.simpleName }}"
                    } else "none"

                    val preview = s.take(50).replace('\n', '/').replace('\r', ' ')
                    XposedBridge.log(
                        "$TAG cls=$cls parent=$parentName ctx=$ctxName spans=$spanInfo " +
                            "len=${s.length} txt=$preview"
                    )
                }
            })
            XposedBridge.log("$TAG hooked setText")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hook failed: $t")
        }
    }
}
