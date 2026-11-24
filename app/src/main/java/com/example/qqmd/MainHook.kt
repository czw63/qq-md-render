package com.example.qqmd

import android.text.Spanned
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Collections
import java.util.WeakHashMap

private const val TAG = "MD"
private const val CLS_AIO = "com.tencent.qqnt.aio.widget.AIOMsgTextView"

class MainHook : IXposedHookLoadPackage {

    private val rendered: MutableMap<TextView, CharSequence> =
        Collections.synchronizedMap(WeakHashMap<TextView, CharSequence>())

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mobileqq") return
        XposedBridge.log("$TAG init ${lpparam.processName}")

        try {
            XposedBridge.hookAllMethods(TextView::class.java, "setText", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args.isEmpty()) return
                    val tv = param.thisObject as? TextView ?: return
                    if (tv.javaClass.name != CLS_AIO) return

                    val raw = param.args[0] as? CharSequence ?: return
                    if (raw is Spanned &&
                        raw.getSpans(0, raw.length, MdMark::class.java).isNotEmpty()
                    ) {
                        return
                    }
                    if (!MdRender.looksLikeMarkdown(raw)) return

                    val styled = MdRender.render(tv, raw) ?: return
                    rendered[tv] = styled
                    param.args[0] = styled
                    XposedBridge.log("$TAG before len=${raw.length}")
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val tv = param.thisObject as? TextView ?: return
                    if (tv.javaClass.name != CLS_AIO) return
                    val styled = rendered[tv] ?: return
                    val t = tv.text ?: return

                    val hasMark = t is Spanned &&
                        t.getSpans(0, t.length, MdMark::class.java).isNotEmpty()
                    XposedBridge.log("$TAG after hasMark=$hasMark spans=${spanCount(t)}")
                    if (hasMark) return
                    if (t.toString() != styled.toString()) return

                    try {
                        tv.setText(styled, TextView.BufferType.SPANNABLE)
                        XposedBridge.log("$TAG restored")
                    } catch (ex: Throwable) {
                        XposedBridge.log("$TAG restore failed: $ex")
                    }
                }
            })
            XposedBridge.log("$TAG hook installed")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hook failed: $t")
        }
    }

    private fun spanCount(t: CharSequence): Int =
        if (t is Spanned) t.getSpans(0, t.length, Any::class.java).size else 0
}
