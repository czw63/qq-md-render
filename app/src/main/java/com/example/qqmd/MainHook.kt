package com.example.qqmd

import android.text.Spanned
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage

private const val TAG = "MD"
private const val CLS_AIO = "com.tencent.qqnt.aio.widget.AIOMsgTextView"
private const val CLS_MDTV = "com.tencent.android.androidbypass.MarkdownTextView"

class MainHook : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mobileqq") return
        XposedBridge.log("$TAG init ${lpparam.processName}")

        try {
            XposedBridge.hookAllMethods(TextView::class.java, "setText", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args.isEmpty()) return
                    val tv = param.thisObject as? TextView ?: return
                    val cls = tv.javaClass.name
                    if (cls != CLS_AIO && cls != CLS_MDTV) return

                    val raw = param.args[0] as? CharSequence ?: return
                    if (raw is Spanned &&
                        raw.getSpans(0, raw.length, MdMark::class.java).isNotEmpty()
                    ) {
                        return
                    }
                    if (!MdRender.looksLikeMarkdown(raw)) return

                    val styled = MdRender.render(tv, raw) ?: return
                    param.args[0] = styled
                    XposedBridge.log("$TAG rendered cls=$cls len=${raw.length}")
                }
            })
            XposedBridge.log("$TAG hook installed")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hook failed: $t")
        }
    }
}
