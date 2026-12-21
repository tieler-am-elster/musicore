package com.vldrzh.musicore.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONException
import org.json.JSONObject

/** The file isn't a Musicore backup, or it can't be used by this version of the app. */
class InvalidMusicoreBackupException(message: String) : IOException(message)

/**
 * A Musicore backup is one zip with the library database, the chats and the settings.
 * The OpenRouter key is never in it: it is encrypted with a key that stays in this phone's Keystore,
 * and a backup file is easy to share by accident. After a restore the key has to be entered again.
 */
class Backup(private val context: Context) {
    private val databaseFile get() = context.getDatabasePath(DATABASE)
    private val chatsFile get() = File(context.filesDir, CHATS)

    /** Writes a backup to [out] and returns how many songs it holds. */
    fun export(out: OutputStream, now: Long = System.currentTimeMillis()) {
        val snapshot = File(context.cacheDir, "backup-snapshot.db")
        snapshot.delete()
        try {
            // A consistent copy that includes what is still in the write-ahead log.
            SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.execSQL("VACUUM INTO ?", arrayOf(snapshot.path))
            }
            val version = SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
            ZipOutputStream(out).use { zip ->
                zip.entry(MANIFEST, JSONObject().put("format", FORMAT).put("schema", version).put("createdAt", now).toString().toByteArray())
                zip.entry(DATABASE, snapshot.readBytes())
                if (chatsFile.exists()) zip.entry(CHATS, chatsFile.readBytes())
                zip.entry(SETTINGS, settingsJson().toString().toByteArray())
            }
        } finally {
            snapshot.delete()
        }
    }

    /**
     * Checks the backup in [input] and, if it is good, puts it in place of the library, the chats and the settings.
     * An older backup is brought up to the current version first. The app must be restarted afterwards,
     * and [closeDatabase] is called just before the library is replaced.
     */
    suspend fun restore(input: InputStream, closeDatabase: () -> Unit) {
        val work = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        val checking = "restore-check.db"
        try {
            val parts = unzip(input, work)
            val manifest = try { JSONObject(parts.getValue(MANIFEST).readText()) } catch (e: JSONException) { throw InvalidMusicoreBackupException("Not a Musicore backup") }
            if (manifest.optInt("format") != FORMAT) throw InvalidMusicoreBackupException("This backup comes from a newer version of Musicore")
            val database = parts[DATABASE] ?: throw InvalidMusicoreBackupException("The backup has no library")
            val settings = parts[SETTINGS]?.let { try { JSONObject(it.readText()) } catch (e: JSONException) { throw InvalidMusicoreBackupException("The backup's settings are damaged") } }

            // Open it as a library. Older ones are upgraded here; newer or damaged ones fail here, before anything is replaced.
            val check = context.getDatabasePath(checking)
            removeDatabase(check)
            database.copyTo(check)
            try {
                val db = MusicDatabase.open(context, checking)
                try {
                    db.musicDao().trackCountOnce()
                } finally {
                    db.close()
                }
            } catch (e: Exception) {
                throw InvalidMusicoreBackupException("The library in this backup can't be opened: ${e.message}")
            }

            closeDatabase()
            val target = databaseFile
            if (target.exists()) target.copyTo(File(target.path + ".before-restore"), overwrite = true)
            removeDatabase(target)
            check.copyTo(target)
            // A clean close leaves no log behind; if one is left, it belongs to the library and goes with it.
            File(check.path + "-wal").takeIf { it.exists() }?.copyTo(File(target.path + "-wal"))
            parts[CHATS]?.copyTo(chatsFile, overwrite = true) ?: chatsFile.delete()
            if (settings != null) applySettings(settings)
        } finally {
            removeDatabase(context.getDatabasePath(checking))
            work.deleteRecursively()
        }
    }

    private fun removeDatabase(file: File) {
        file.delete()
        File(file.path + "-wal").delete()
        File(file.path + "-shm").delete()
        File(file.path + "-journal").delete()
    }

    private fun ZipOutputStream.entry(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    /** Only the files a backup holds are unpacked, so no path in the zip can reach anywhere else. */
    private fun unzip(input: InputStream, into: File): Map<String, File> {
        val found = HashMap<String, File>()
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory || entry.name !in FILES) continue
                    val file = File(into, entry.name)
                    file.outputStream().use { zip.copyTo(it) }
                    found[entry.name] = file
                }
            }
        } catch (e: java.util.zip.ZipException) {
            throw InvalidMusicoreBackupException("Not a Musicore backup")
        }
        if (MANIFEST !in found) throw InvalidMusicoreBackupException("Not a Musicore backup")
        return found
    }

    private fun settingsJson(): JSONObject {
        val root = JSONObject()
        for (name in PREFS) {
            val values = JSONObject()
            for ((key, value) in context.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                if (name == "sorting" && key in NEVER_BACKED_UP) continue
                if (value is Boolean || value is Int || value is Long || value is String || value is Float) values.put(key, value)
            }
            root.put(name, values)
        }
        return root
    }

    private fun applySettings(root: JSONObject) {
        for (name in PREFS) {
            val values = root.optJSONObject(name) ?: continue
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val edit = prefs.edit()
            // What is not in the backup goes, apart from the key and the running cost, which belong to this phone.
            for (key in prefs.all.keys) if (!(name == "sorting" && key in NEVER_BACKED_UP)) edit.remove(key)
            for (key in values.keys()) {
                if (name == "sorting" && key in NEVER_BACKED_UP) continue
                when (val value = values.get(key)) {
                    is Boolean -> edit.putBoolean(key, value)
                    is Int -> edit.putInt(key, value)
                    is Long -> edit.putLong(key, value)
                    is Double -> edit.putFloat(key, value.toFloat())
                    is String -> edit.putString(key, value)
                }
            }
            edit.commit()
        }
    }

    companion object {
        const val FORMAT = 1
        const val DATABASE = "musicore.db"
        const val CHATS = "chats.json"
        const val SETTINGS = "settings.json"
        const val MANIFEST = "manifest.json"
        private val FILES = setOf(DATABASE, CHATS, SETTINGS, MANIFEST)
        private val PREFS = listOf("ui", "sorting")
        private val NEVER_BACKED_UP = setOf("key", "run", "spent")

        fun suggestedName(now: Long = System.currentTimeMillis()): String =
            "musicore-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now)) + ".zip"
    }
}

private fun File.readText() = readBytes().decodeToString()
