package com.example.qqmd

import android.text.Spanned
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

private const val TAG = "MD"
private const val CLS_AIO = "com.tencent.qqnt.aio.widget.AIOMsgTextView"
private const val CLS_MDTV = "com.tencent.android.androidbypass.MarkdownTextView"

class MainHook : IXposedHookLoadPackage {

    private val pending: MutableMap<TextView, CharSequence> =
        Collections.synchronizedMap(WeakHashMap<TextView, CharSequence>())

    private val directSetText: Method? = try {
        TextView::class.java.getDeclaredMethod(
            "setText", CharSequence::class.java, TextView.BufferType::class.java
        )
    } catch (t: Throwable) {
        null
    }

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

                    if (cls == CLS_AIO) {
                        if (!MdRender.looksLikeMarkdown(raw)) return
                        val styled = MdRender.render(tv, raw) ?: return
                        pending[tv] = styled
                        param.args[0] = styled
                        XposedBridge.log("$TAG aio-before len=${raw.length}")
                    } else {
                        pending[tv] = raw
                        XposedBridge.log("$TAG md-raw ${raw.toString().take(50).replace('\n', '/')}")
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val tv = param.thisObject as? TextView ?: return
                    val cls = tv.javaClass.name
                    if (cls != CLS_AIO && cls != CLS_MDTV) return

                    val t = tv.text ?: return
                    val hasMark = t is Spanned &&
                        t.getSpans(0, t.length, MdMark::class.java).isNotEmpty()
                    if (hasMark) return

                    val src = pending[tv] ?: return

                    if (cls == CLS_AIO) {
                        if (t.toString() != src.toString()) return
                        try {
                            tv.setText(src, TextView.BufferType.SPANNABLE)
                            XposedBridge.log("$TAG aio-restored")
                        } catch (ex: Throwable) {
                            XposedBridge.log("$TAG aio-restore failed: $ex")
                        }
                    } else {
                        if (!MdRender.looksLikeMarkdown(src)) return
                        val styled = MdRender.render(tv, src) ?: return
                        try {
                            val m = directSetText
                            if (m != null) {
                                m.invoke(tv, styled, TextView.BufferType.SPANNABLE)
                            } else {
                                tv.text = styled
                            }
                            XposedBridge.log("$TAG md-override len=${src.length}")
                        } catch (ex: Throwable) {
                            XposedBridge.log("$TAG md-override failed: $ex")
                        }
                    }
                }
            })
            XposedBridge.log("$TAG hook installed")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hook failed: $t")
        }
    }
}
