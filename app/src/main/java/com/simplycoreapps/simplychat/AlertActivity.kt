package com.simplycoreapps.simplychat

import android.app.KeyguardManager
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Schermo intero (anche a telefono bloccato) per un avviso giocata. */
class AlertActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val title = intent.getStringExtra(Config.EXTRA_TITLE) ?: "SimplyChat"
        val text = intent.getStringExtra(Config.EXTRA_TEXT) ?: ""
        val link = intent.getStringExtra(Config.EXTRA_LINK)
        val notifId = intent.getIntExtra(Config.EXTRA_NOTIF_ID, 0)
        val dp = resources.displayMetrics.density

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((24 * dp).toInt(), (48 * dp).toInt(), (24 * dp).toInt(), (48 * dp).toInt())
            setBackgroundColor(getColor(R.color.simply_dark))
        }
        root.addView(TextView(this).apply {
            this.text = "SimplyChat · Giocata"
            setTextColor(getColor(R.color.white)); alpha = 0.7f; textSize = 16f; gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            this.text = title
            setTextColor(getColor(R.color.white)); textSize = 30f; setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(0, (24 * dp).toInt(), 0, (12 * dp).toInt())
        })
        root.addView(TextView(this).apply {
            this.text = text
            setTextColor(getColor(R.color.white)); textSize = 20f; gravity = Gravity.CENTER
            setPadding(0, 0, 0, (48 * dp).toInt())
        })
        fun btn(label: String, color: Int, esito: String) = Button(this).apply {
            this.text = label; textSize = 22f
            setTextColor(getColor(R.color.white)); setBackgroundColor(getColor(color))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (72 * dp).toInt()).apply {
                topMargin = (16 * dp).toInt()
            }
            setOnClickListener { choose(link, esito, notifId) }
        }
        root.addView(btn("✅ Giocata", R.color.ok_green, "giocata"))
        root.addView(btn("❌ Saltata", R.color.skip_red, "saltata"))
        root.addView(Button(this).apply {
            this.text = "Apri"; textSize = 18f
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (60 * dp).toInt()).apply {
                topMargin = (16 * dp).toInt()
            }
            setOnClickListener { choose(link, null, notifId) }
        })
        setContentView(root)
    }

    private fun choose(link: String?, esito: String?, notifId: Int) {
        Notifier.cancel(this, notifId)
        val km = getSystemService(KeyguardManager::class.java)
        val go = { startActivity(Notifier.openIntent(this, link, esito, notifId)); finish() }
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { go() }
            })
        } else go()
    }
}
