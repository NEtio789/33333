package com.recorte.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast

/** Actividad transparente: lanza la captura y se cierra al instante. */
class TriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val service = CaptureService.instance
        if (service == null) {
            Toast.makeText(this, "Activa Recorte en Accesibilidad", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else {
            service.startCapture()
        }
        finish()
    }
}
