package app.folio.reader.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.util.UUID

class LibraryStore(val context: Context) : SQLiteOpenHelper(context, "folio.db", null, 1) {
    val directory = File(context.filesDir, "documents").apply { mkdirs() }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE documents(id TEXT PRIMARY KEY, name TEXT NOT NULL, bytes INTEGER NOT NULL, pages INTEGER NOT NULL, added INTEGER NOT NULL, opened INTEGER NOT NULL DEFAULT 0, page INTEGER NOT NULL DEFAULT 0, starred INTEGER NOT NULL DEFAULT 0, collection TEXT NOT NULL DEFAULT '', locked INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE bookmarks(document TEXT NOT NULL, page INTEGER NOT NULL, PRIMARY KEY(document,page), FOREIGN KEY(document) REFERENCES documents(id) ON DELETE CASCADE)")
    }
    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    fun file(document: Document) = File(directory, "${document.id}.pdf")
    @Synchronized fun all(): List<Document> = readableDatabase.rawQuery("SELECT * FROM documents ORDER BY opened DESC, added DESC", null).use { c ->
        buildList { while(c.moveToNext()) add(Document(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3), c.getLong(4), c.getLong(5), c.getInt(6), c.getInt(7) != 0, c.getString(8), c.getInt(9) != 0)) }
    }
    @Synchronized fun add(source: File, name: String, pages: Int, locked: Boolean = false): Document {
        val doc = Document(UUID.randomUUID().toString(), name.replace(Regex("\\.pdf$",RegexOption.IGNORE_CASE),"").take(160), source.length(), pages, System.currentTimeMillis(), locked = locked)
        val target = file(doc)
        try {
            source.copyTo(target)
            val values = ContentValues().apply {
                put("id", doc.id); put("name", doc.name); put("bytes", doc.bytes); put("pages", pages); put("added", doc.added); put("locked", if(locked) 1 else 0)
            }
            writableDatabase.insertOrThrow("documents", null, values)
            return doc
        } catch (e: Exception) { target.delete(); throw e }
    }
    @Synchronized fun update(doc: Document) {
        val values = ContentValues().apply {
            put("name", doc.name); put("starred", if(doc.starred) 1 else 0); put("collection", doc.collection)
        }
        writableDatabase.update("documents", values, "id=?", arrayOf(doc.id))
    }
    /** Update only the requested library columns, preserving reading progress and concurrent metadata. */
    @Synchronized fun updateBatch(ids:Collection<String>,starred:Boolean?=null,collection:String?=null):Int {
        require(starred!=null || collection!=null) { "Choose a library change." }
        val values=ContentValues().apply {
            starred?.let { put("starred",it) }
            collection?.let { put("collection",it.trim().take(160)) }
        }
        val database=writableDatabase
        var updated=0
        database.beginTransaction()
        try {
            ids.distinct().forEach { id -> updated+=database.update("documents",values,"id=?",arrayOf(id)) }
            database.setTransactionSuccessful()
        } finally { database.endTransaction() }
        return updated
    }
    @Synchronized fun reading(id:String,page:Int,pages:Int?=null,opened:Long?=null) {
        val values=ContentValues().apply { put("page",page); pages?.let { put("pages",it) }; opened?.let { put("opened",it) } }
        writableDatabase.update("documents",values,"id=?",arrayOf(id))
    }
    @Synchronized fun remove(doc: Document) {
        check(!file(doc).exists() || file(doc).delete()) { "Couldn't remove the local copy. Please try again." }
        writableDatabase.delete("documents", "id=?", arrayOf(doc.id))
    }
    @Synchronized fun bookmarks(id: String): Set<Int> = readableDatabase.rawQuery("SELECT page FROM bookmarks WHERE document=? ORDER BY page", arrayOf(id)).use { c -> buildSet { while(c.moveToNext()) add(c.getInt(0)) } }
    @Synchronized fun bookmark(id: String, page: Int, enabled: Boolean) {
        if(enabled) writableDatabase.insertWithOnConflict("bookmarks", null, ContentValues().apply { put("document", id); put("page", page) }, SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("bookmarks", "document=? AND page=?", arrayOf(id, page.toString()))
    }
}
