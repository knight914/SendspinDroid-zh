package com.sendspindroid.lite

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Minimal first-run configuration screen.
 * Stores the MA server URL and long-lived token, then starts the playback service.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = LiteConfig(this)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        root.addView(TextView(this).apply {
            text = "Sendspin Lite"
            textSize = 20f
        })

        val urlField = EditText(this).apply {
            hint = "Music Assistant 地址，例如 http://192.168.110.15:8095"
            setText(prefs.serverUrl)
            setSingleLine()
        }
        root.addView(urlField)

        val tokenField = EditText(this).apply {
            hint = "长期访问令牌"
            setText(prefs.token)
            setSingleLine()
        }
        root.addView(tokenField)

        val nameField = EditText(this).apply {
            hint = "播放器名称（默认 X08E Sendspin Lite）"
            setText(prefs.playerName)
            setSingleLine()
        }
        root.addView(nameField)

        root.addView(Button(this).apply {
            text = "保存并启动"
            gravity = Gravity.CENTER
            setOnClickListener {
                prefs.serverUrl = urlField.text.toString().trim()
                prefs.token = tokenField.text.toString().trim()
                prefs.playerName = nameField.text.toString().trim().ifEmpty { "X08E Sendspin Lite" }
                startForegroundServiceCompat()
                finish()
            }
        })

        root.addView(TextView(this).apply {
            text = "保存后服务在后台运行，手机/音箱重启会自动启动。"
            textSize = 12f
        })

        setContentView(root)
    }

    private fun startForegroundServiceCompat() {
        val intent = Intent(this, LiteService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
