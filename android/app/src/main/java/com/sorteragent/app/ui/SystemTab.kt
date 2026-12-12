package com.sorteragent.app.ui

import androidx.appcompat.app.AppCompatActivity
import com.sorteragent.app.data.DeviceInfo

/** "System" tab: device architecture & health. Read-only, offline. */
class SystemTab(private val act: AppCompatActivity, private val ui: Ui) {
    fun render() {
        ui.caption("ShotSort · System")
        ui.title("Device architecture & health")
        val ram = DeviceInfo.ram(act); val st = DeviceInfo.storage(); val bat = DeviceInfo.battery(act)
        ui.card {
            caption("Health")
            meter(ram.label, ram.fraction, ram.detail)
            meter(st.label, st.fraction, st.detail)
            if (bat != null && bat.percent >= 0)
                meter("Battery", bat.percent / 100f, listOfNotNull(bat.status, bat.tempC?.let { "%.1f °C".format(it) }, "health: ${bat.health}",
                    if (bat.voltageMv > 0) "%.2f V".format(bat.voltageMv / 1000f) else null, bat.tech.ifBlank { null }).joinToString(" · "))
        }
        ui.card {
            caption("Architecture")
            for ((k, v) in DeviceInfo.architecture()) kv(k, v)
        }
        ui.card {
            caption("How ShotSort runs on this phone")
            p("Sort engine → on-device OCR + face check (ML Kit, offline) → topic folders + Excel/Word reports in Documents/Sorter Report.\nClean → junk scan inside your storage only, confirm before delete, logged.\nAd Shield → Android Private DNS (system setting), no VPN, no root.\nNetwork → none, unless you add your own Gemini key for the optional Unclear pass.", 13f)
        }
        ui.button("Refresh", outlined = true) { (act as? MainActivity)?.recreateTab() }
    }
}
