package dev.funglass.xposed.ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "FunGlass (Lightweight Alpha)"
            textSize = 22f
        })
        root.addView(TextView(this).apply {
            text = "1. Enable this module in Vector -> Modul\n" +
                "2. Check System UI (com.android.systemui)\n" +
                "3. Reload SystemUI: pkill -f com.android.systemui\n" +
                "4. Open Vector -> Log to inspect Vivo Funtouch OS 15 views."
            textSize = 15f
        })
        setContentView(root)
    }
}
