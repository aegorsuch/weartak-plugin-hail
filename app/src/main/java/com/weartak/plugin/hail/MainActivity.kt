package com.weartak.plugin.hail

import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private lateinit var runtime: HailRuntime
    private lateinit var enabledSwitch: Switch
    private lateinit var status: TextView
    private lateinit var pairing: TextView
    private var rendering = false
    private val observer: (HailRuntime.Snapshot) -> Unit = { value ->
        runOnUiThread { render(value) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        runtime = HailRuntime.get(this)
        val padding = (18 * resources.displayMetrics.density).toInt()
        enabledSwitch = Switch(this).apply {
            text = getString(R.string.hail_enabled)
            setOnCheckedChangeListener { _, checked ->
                if (!rendering) {
                    isEnabled = false
                    thread(name = "hail-setting") {
                        val saved = runtime.setEnabled(checked)
                        runOnUiThread {
                            isEnabled = true
                            render(runtime.snapshot())
                            if (!saved) Toast.makeText(this@MainActivity, R.string.hail_save_failed, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        status = TextView(this).apply { textSize = 16f }
        pairing = TextView(this).apply {
            textSize = 20f
            setTextIsSelectable(false)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.app_name)
                textSize = 20f
            })
            addView(enabledSwitch)
            addView(status)
            addView(pairing)
            addView(Button(this@MainActivity).apply {
                text = getString(R.string.hail_pair)
                setOnClickListener { runtime.requestPairingCode() }
            })
            addView(Button(this@MainActivity).apply {
                text = getString(R.string.hail_check_license)
                setOnClickListener { runtime.refreshLicense() }
            })
        }
        setContentView(ScrollView(this).apply { addView(content) })
    }

    override fun onStart() {
        super.onStart()
        runtime.addObserver(observer)
    }

    override fun onStop() {
        runtime.removeObserver(observer)
        super.onStop()
    }

    private fun render(snapshot: HailRuntime.Snapshot) {
        rendering = true
        enabledSwitch.isChecked = snapshot.enabled
        rendering = false
        status.text = snapshot.message
        pairing.text = snapshot.pairingCode?.let { getString(R.string.hail_pairing_code, it) } ?: ""
    }
}
