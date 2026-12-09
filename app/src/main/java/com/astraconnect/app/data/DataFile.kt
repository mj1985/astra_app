package com.astraconnect.app.data

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Lesen und Schreiben der Datendateien (Fahrtenbuch, Messpunkte, Standorte, Kosten, Orte).
 *
 * Schreiben geht erst in `<name>.tmp`, die dann in einem Schritt die alte Datei ersetzt. Bricht der Prozess
 * mittendrin ab, bleibt der alte Stand vollständig erhalten.
 *
 * Ist eine Datei trotzdem unlesbar, wird sie als `<name>.corrupt-<Zeit>` beiseitegelegt. Sonst würde das
 * nächste Speichern sie durch eine fast leere Liste ersetzen und alle Einträge wären verloren.
 */
internal object DataFile {
    private const val TAG = "DataFile"

    fun write(file: File, text: String) {
        val dir = file.absoluteFile.parentFile
        dir?.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            // Erst auf die Platte, dann umbenennen – sonst kann nach einem Stromausfall eine leere Datei übrig bleiben
            out.fd.sync()
        }
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Inhalt als JSON-Array; leer, wenn die Datei fehlt oder unlesbar ist (dann beiseitegelegt). */
    fun readArray(file: File): JSONArray = read(file) { JSONArray(it) } ?: JSONArray()

    /** Inhalt als JSON-Objekt; leer, wenn die Datei fehlt oder unlesbar ist (dann beiseitegelegt). */
    fun readObject(file: File): JSONObject = read(file) { JSONObject(it) } ?: JSONObject()

    private fun <T> read(file: File, parse: (String) -> T): T? {
        if (!file.exists()) return null
        return try {
            parse(file.readText())
        } catch (e: Exception) {
            quarantine(file, e)
            null
        }
    }

    private fun quarantine(file: File, cause: Exception) {
        val target = File(file.absoluteFile.parentFile, "${file.name}.corrupt-${System.currentTimeMillis()}")
        val moved = file.renameTo(target)
        Log.w(TAG, "${file.name} ist unlesbar – " +
            if (moved) "beiseitegelegt als ${target.name}" else "konnte nicht beiseitegelegt werden", cause)
    }
}
