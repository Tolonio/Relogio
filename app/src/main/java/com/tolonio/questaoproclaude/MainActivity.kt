package com.tolonio.questaoproclaude

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var permCard: View
    private lateinit var permFiles: Button
    private lateinit var permNotif: Button
    private lateinit var permBattery: Button
    private lateinit var permOverlay: Button
    private lateinit var permAccess: Button
    private lateinit var claudeStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Notifs.createChannels(this)

        status = findViewById(R.id.status)
        toggle = findViewById(R.id.toggle)
        permCard = findViewById(R.id.permCard)
        permFiles = findViewById(R.id.permFiles)
        permNotif = findViewById(R.id.permNotif)
        permBattery = findViewById(R.id.permBattery)
        permOverlay = findViewById(R.id.permOverlay)
        permAccess = findViewById(R.id.permAccess)
        permAccess.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        findViewById<CheckBox>(R.id.autoSend).apply {
            isChecked = Prefs.autoSend(this@MainActivity)
            setOnCheckedChangeListener { _, v ->
                Prefs.setAutoSend(this@MainActivity, v)
                refresh()
            }
        }
        claudeStatus = findViewById(R.id.claudeStatus)

        toggle.setOnClickListener {
            val on = !Prefs.enabled(this)
            Prefs.setEnabled(this, on)
            if (on) WatchService.start(this) else WatchService.stop(this)
            refresh()
        }
        permFiles.setOnClickListener { askFiles() }
        permNotif.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
            }
        }
        permBattery.setOnClickListener { askBattery() }
        permOverlay.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        findViewById<CheckBox>(R.id.autoOpen).apply {
            isChecked = Prefs.autoOpen(this@MainActivity)
            setOnCheckedChangeListener { _, v ->
                Prefs.setAutoOpen(this@MainActivity, v)
                refresh()
            }
        }

        val box = findViewById<LinearLayout>(R.id.sources)
        for (s in Files.SOURCES) {
            val check = CheckBox(this).apply {
                text = s.label
                isChecked = Prefs.source(this@MainActivity, s.key, s.default)
                setTextAppearance(R.style.Check)
                setTextColor(getColor(R.color.text))
                buttonTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.accent))
                minHeight = (44 * resources.displayMetrics.density).toInt()
                setOnCheckedChangeListener { _, v -> Prefs.setSource(this@MainActivity, s.key, v) }
            }
            box.addView(check)
        }

        val prompt = findViewById<EditText>(R.id.prompt)
        prompt.setText(Prefs.prompt(this))
        prompt.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = Prefs.setPrompt(this@MainActivity, s.toString())
        })

        findViewById<Button>(R.id.sendLatest).setOnClickListener {
            startActivity(
                Intent(this, SendActivity::class.java).putExtra(SendActivity.EXTRA_MODE, SendActivity.MODE_LATEST)
            )
        }

        // Primeira abertura: já pede o essencial.
        if (!hasFiles()) askFiles()
        else if (Build.VERSION.SDK_INT >= 33 && !hasNotif()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.enabled(this)) WatchService.start(this)
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun hasFiles(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun hasNotif(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun hasBattery(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun askFiles() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1)
        }
    }

    @SuppressLint("BatteryLife")
    private fun askBattery() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun refresh() {
        val on = Prefs.enabled(this)
        val files = hasFiles()
        status.text = when {
            on && !files -> "Ligado, mas sem acesso aos arquivos"
            on -> "Ligado: avisando quando chegar arquivo"
            else -> "Desligado"
        }
        toggle.text = if (on) "Desligar" else "Ligar"
        permFiles.visibility = if (files) View.GONE else View.VISIBLE
        permNotif.visibility = if (hasNotif()) View.GONE else View.VISIBLE
        permBattery.visibility = if (hasBattery()) View.GONE else View.VISIBLE
        val overlayOk = !Prefs.autoOpen(this) || Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(this)
        permOverlay.visibility = if (overlayOk) View.GONE else View.VISIBLE
        val accessOk = !Prefs.autoSend(this) || AutoSendService.enabled(this)
        permAccess.visibility = if (accessOk) View.GONE else View.VISIBLE
        permCard.visibility = if (files && hasNotif() && hasBattery() && overlayOk && accessOk) View.GONE else View.VISIBLE
        claudeStatus.text = if (Claude.installed(this)) "App do Claude encontrado"
        else "App do Claude não encontrado: vai abrir a lista de apps para compartilhar"
    }
}
