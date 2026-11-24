package com.example.qqmd

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class CodeClickSpan(private val code: String) : ClickableSpan() {
    override fun onClick(widget: View) {
        CodeDialog.show(widget.context, code)
    }

    override fun updateDrawState(ds: TextPaint?) {
        // keep original style
    }
}

object CodeDialog {

    fun show(ctx: Context, code: String) {
        try {
            val d = ctx.resources.displayMetrics.density
            val pad = (16 * d).toInt()

            val dialog = Dialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
            dialog.setCanceledOnTouchOutside(true)

            val root = LinearLayout(ctx)
            root.orientation = LinearLayout.VERTICAL
            root.setPadding(pad, pad, pad, pad)
            root.setBackgroundColor(Color.parseColor("#26323F"))

            val title = TextView(ctx)
            title.text = "代码"
            title.setTextColor(Color.parseColor("#9FB3C8"))
            title.textSize = 12f
            root.addView(title)

            val body = TextView(ctx)
            body.typeface = Typeface.MONOSPACE
            body.text = code
            body.setTextColor(Color.parseColor("#F2F5F8"))
            body.textSize = 13f
            body.setTextIsSelectable(true)
            body.setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())

            val scroll = ScrollView(ctx)
            scroll.addView(body)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            root.addView(scroll, lp)

            val btn = Button(ctx)
            btn.text = "复制"
            btn.setOnClickListener {
                try {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("code", code))
                    Toast.makeText(ctx, "已复制", Toast.LENGTH_SHORT).show()
                } catch (ignored: Throwable) {
                }
                dialog.dismiss()
            }
            root.addView(btn)

            dialog.setContentView(root)
            dialog.show()

            val w = dialog.window
            if (w != null) {
                val dm = ctx.resources.displayMetrics
                w.setLayout((dm.widthPixels * 0.9f).toInt(), (dm.heightPixels * 0.6f).toInt())
                w.setBackgroundDrawableResource(android.R.color.transparent)
            }
        } catch (t: Throwable) {
        }
    }
}
