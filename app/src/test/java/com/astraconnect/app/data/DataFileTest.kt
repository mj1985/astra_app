package com.astraconnect.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

class DataFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun corruptCopies(dir: File, name: String) =
        dir.listFiles().orEmpty().filter { it.name.startsWith("$name.corrupt-") }

    @Test
    fun write_replacesExistingFile_andLeavesNoTmp() {
        val dir = tmp.newFolder("d")
        val f = File(dir, "x.json")
        DataFile.write(f, "[1]")
        DataFile.write(f, "[1,2]")
        assertEquals(2, DataFile.readArray(f).length())
        assertEquals(listOf("x.json"), dir.list()!!.toList())
    }

    @Test
    fun write_createsMissingFolder() {
        val f = File(tmp.root, "neu/unter/x.json")
        DataFile.write(f, "{}")
        assertTrue(f.isFile)
    }

    @Test
    fun missingFile_isEmpty_andNotCreated() {
        val f = File(tmp.root, "fehlt.json")
        assertEquals(0, DataFile.readArray(f).length())
        assertEquals(0, DataFile.readObject(f).length())
        assertFalse(f.exists())
    }

    @Test
    fun unreadableFile_isSetAside_notOverwrittenBySave() {
        val dir = tmp.newFolder("v")
        val f = File(dir, "kosten.json")
        f.writeText("""{"fuel":[{"id":"a","at":"2026-11-01T08:00:00Z","pri""") // abgebrochen geschrieben
        val book = CostBook(f)

        assertTrue(book.fuel().isEmpty())
        val copies = corruptCopies(dir, "kosten.json")
        assertEquals(1, copies.size)
        assertTrue(copies.single().readText().startsWith("""{"fuel":[{"id":"a""""))

        // Neuer Eintrag landet in einer neuen Datei – die beiseitegelegte bleibt unverändert
        book.saveFuel(FuelEntry("b", Instant.parse("2026-11-02T08:00:00Z"), 1.79, 30.0))
        assertEquals(listOf("b"), book.fuel().map { it.id })
        assertEquals(1, corruptCopies(dir, "kosten.json").size)
        assertTrue(corruptCopies(dir, "kosten.json").single().readText().startsWith("""{"fuel":[{"id":"a""""))
    }

    @Test
    fun emptyFile_isSetAside() {
        val dir = tmp.newFolder("e")
        val f = File(dir, "energy_log.json").apply { writeText("") }
        assertTrue(EnergyLog(f).all().isEmpty())
        assertFalse(f.exists())
        assertEquals(1, corruptCopies(dir, "energy_log.json").size)
    }

    @Test
    fun tripStore_keepsEntriesAcrossWrites() {
        val dir = tmp.newFolder("t")
        val f = File(dir, "fahrtenbuch.json")
        DataFile.write(f, JSONArray().put(JSONObject().put("key", "k1")).toString())
        assertEquals("k1", TripStore(f, tmp.newFolder("exp")).rawEntries().getJSONObject(0).getString("key"))
    }
}
