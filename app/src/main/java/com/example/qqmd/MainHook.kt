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

    @Volatile
    private var mdtvProbed = false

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
                        MdRender.styleTextView(tv)
                    } else {
                        pending[tv] = raw
                        if (!mdtvProbed) {
                            mdtvProbed = true
                            probe(tv)
                        }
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
                        } catch (ignored: Throwable) {
                        }
                    } else {
                        if (!MdRender.looksLikeMarkdown(src)) return
                        val styled = MdRender.render(tv, src) ?: return
                        try {
                            MdRender.styleTextView(tv)
                            directSetText?.invoke(tv, styled, TextView.BufferType.SPANNABLE)
                        } catch (ex: Throwable) {
                            XposedBridge.log("$TAG override failed: $ex")
                        }
                    }
                }
            })
            XposedBridge.log("$TAG hook installed")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hook failed: $t")
        }
    }

    private fun probe(tv: TextView) {
        val c = tv.javaClass
        XposedBridge.log("$TAG probe class=${c.name} super=${c.superclass?.name}")

        var k: Class<*>? = c
        while (k != null && k != TextView::class.java) {
            try {
                for (f in k.declaredFields) {
                    if (f.type != String::class.java && f.type != CharSequence::class.java) continue
                    try {
                        f.isAccessible = true
                        val v = f.get(tv) as? CharSequence ?: continue
                        if (v.length < 4 || v.length > 8000) continue
                        if (!looksMd(v.toString())) continue
                        XposedBridge.log("$TAG field ${f.name}=${v.toString().take(90).replace('\n', '/')}")
                    } catch (ignored: Throwable) {
                    }
                }
            } catch (ignored: Throwable) {
            }
            k = k.superclass
        }

        try {
            for (m in c.declaredMethods) {
                val hasText = m.parameterTypes.any {
                    it == String::class.java || it == CharSequence::class.java
                }
                if (!hasText) continue
                try {
                    XposedBridge.hookMethod(m, object : XC_MethodHook() {
                        override fun beforeHookedMethod(p: MethodHookParam) {
                            val s = p.args.firstOrNull { it is CharSequence } as? CharSequence
                                ?: return
                            if (!looksMd(s.toString())) return
                            XposedBridge.log(
                                "$TAG method ${m.name} len=${s.length} " +
                                    s.toString().take(80).replace('\n', '/')
                            )
                        }
                    })
                    XposedBridge.log("$TAG hooked ${m.name}(${m.parameterTypes.joinToString { it.simpleName }})")
                } catch (ex: Throwable) {
                    XposedBridge.log("$TAG hook ${m.name} failed: $ex")
                }
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG methods probe failed: $t")
        }
    }

    private fun looksMd(s: String): Boolean =
        s.contains("**") || s.contains("```") || s.contains("~~") || s.contains("|")
}
