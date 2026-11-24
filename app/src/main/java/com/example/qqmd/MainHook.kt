package com.example.qqmd

import android.graphics.Canvas
import android.text.Layout
import android.text.StaticLayout
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.File
import java.util.Collections
import java.util.WeakHashMap

private const val TAG = "MD_PROBE"

class MainHook : IXposedHookLoadPackage {

    private val seen: MutableSet<CharSequence> =
        Collections.newSetFromMap(WeakHashMap<CharSequence, Boolean>())
    private val mdRegex = Regex("""(\*\*|~~|```|\]\(|^#{1,6} |^\s*[-*+]\s|^> )""", RegexOption.MULTILINE)
    private var logFile: File? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.tencent.mobileqq") return
        log("init process=${lpparam.processName}")
        hookSetText()
        hookStaticLayout()
        hookCanvas()
    }

    private fun hookSetText() {
        try {
            XposedBridge.hookAllMethods(TextView::class.java, "setText", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val tv = param.thisObject as? TextView ?: return
                    val text = tv.text ?: return
                    hit("TextView.setText", tv.javaClass.name, text)
                }
            })
            log("hooked TextView.setText")
        } catch (t: Throwable) {
            log("TextView.setText failed: $t")
        }
    }

    private fun hookStaticLayout() {
        try {
            XposedBridge.hookAllConstructors(StaticLayout::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val cs = param.args.firstOrNull { it is CharSequence } as? CharSequence ?: return
                    hit("StaticLayout.ctor", "StaticLayout", cs)
                }
            })
            log("hooked StaticLayout ctor")
        } catch (t: Throwable) {
            log("StaticLayout ctor failed: $t")
        }

        try {
            val builderCls = XposedHelpers.findClass("android.text.StaticLayout\$Builder", null)
            XposedBridge.hookAllMethods(builderCls, "setText", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val cs = param.args.getOrNull(0) as? CharSequence ?: return
                    hit("StaticLayout.Builder.setText", "Builder", cs)
                }
            })
            log("hooked StaticLayout.Builder.setText")
        } catch (t: Throwable) {
            log("Builder failed: $t")
        }

        try {
            XposedBridge.hookAllConstructors(Layout::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val cs = param.args.firstOrNull { it is CharSequence } as? CharSequence ?: return
                    val cls = param.thisObject?.javaClass?.name ?: "Layout"
                    hit("Layout.ctor", cls, cs)
                }
            })
            log("hooked Layout ctor")
        } catch (t: Throwable) {
            log("Layout ctor failed: $t")
        }
    }

    private fun hookCanvas() {
        try {
            val methods = Canvas::class.java.declaredMethods.filter { it.name == "drawText" }
            methods.forEach { m ->
                try {
                    XposedBridge.hookMethod(m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val cs = param.args.firstOrNull { it is CharSequence } as? CharSequence ?: return
                            hit("Canvas.drawText/${param.args.size}", "Canvas", cs)
                        }
                    })
                } catch (ignored: Throwable) {
                }
            }
            log("hooked Canvas.drawText x${methods.size}")
        } catch (t: Throwable) {
            log("Canvas failed: $t")
        }
    }

    private fun hit(src: String, cls: String, cs: CharSequence) {
        if (cs.length < 8 || cs.length > 4000) return
        val s = cs.toString()
        if (!mdRegex.containsMatchIn(s)) return
        if (!seen.add(s)) return
        val line = "$src | $cls | len=${s.length} | ${s.replace('\n', '/').take(120)}"
        log(line)
        append(line)
    }

    private fun log(msg: String) {
        XposedBridge.log("$TAG $msg")
    }

    private fun append(line: String) {
        try {
            val f = logFile ?: File("/data/data/com.tencent.mobileqq/files/mdprobe.log")
                .also { logFile = it }
            f.appendText(line + "\n")
        } catch (ignored: Throwable) {
        }
    }
}
