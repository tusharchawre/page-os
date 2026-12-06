package app.pageos.data.sync

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.MessageDigest

/**
 * How Focus Protocol (FP) reads and writes PageOS's library; FP carries it to the Mac and adds
 * the pages read to its reading habit (docs/MAC_PORT.md §9). Only FP may call: its package, and
 * the signing certificate it had the first time it called (pinned then).
 *
 *  - `content://<auth>/changes?since=<ms>` (read): [SyncChanges] as JSON
 *  - `call("apply", extras["json"] = SyncPayload)`: answers `extras["json"]` = [SyncApplied]
 *  - `content://<auth>/book/<hash>` (read): the book file
 *  - `content://<auth>/incoming/<hash>` (write): a book file for the next apply
 */
class SyncProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun syncStore(): SyncStore
    }

    private val store by lazy {
        EntryPointAccessors.fromApplication(context!!.applicationContext, Deps::class.java).syncStore()
    }

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        checkCaller()
        if (method != "apply") return null
        val payload = syncJson.decodeFromString(SyncPayload.serializer(), extras?.getString("json") ?: "{}")
        val result = runBlocking { store.apply(payload) }
        return Bundle().apply { putString("json", syncJson.encodeToString(SyncApplied.serializer(), result)) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        checkCaller()
        val segments = uri.pathSegments
        return when (segments.firstOrNull()) {
            "changes" -> {
                require(mode == "r")
                val since = uri.getQueryParameter("since")?.toLongOrNull() ?: 0
                val text = syncJson.encodeToString(SyncChanges.serializer(), runBlocking { store.changes(since) })
                pipe(text.toByteArray())
            }
            "book" -> {
                require(mode == "r")
                val file = runBlocking { store.bookFile(hash(segments)) } ?: throw java.io.FileNotFoundException()
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            "incoming" -> {
                require(mode.startsWith("w"))
                store.show("Getting a book from your Mac…")
                val file = File(store.incoming, "${hash(segments)}.epub")
                ParcelFileDescriptor.open(
                    file,
                    ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
                )
            }
            else -> throw java.io.FileNotFoundException(uri.toString())
        }
    }

    private fun hash(segments: List<String>): String =
        segments.getOrNull(1)?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: throw java.io.FileNotFoundException()

    /** Writes [bytes] into a pipe from a thread; the reader gets the other end. */
    private fun pipe(bytes: ByteArray): ParcelFileDescriptor {
        val (read, write) = ParcelFileDescriptor.createPipe()
        Thread {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { it.write(bytes) }
        }.start()
        return read
    }

    private fun checkCaller() {
        val ctx = context!!
        val uid = Binder.getCallingUid()
        if (uid == android.os.Process.myUid()) return
        val pm = ctx.packageManager
        val pkg = pm.getPackagesForUid(uid)?.firstOrNull { it in ALLOWED }
            ?: throw SecurityException("PageOS shares its library with Focus Protocol only")
        val digest = certDigest(pm, pkg) ?: throw SecurityException("Unsigned caller")
        val prefs = ctx.getSharedPreferences("sync", Context.MODE_PRIVATE)
        val pinned = prefs.getString("cert:$pkg", null)
        if (pinned == null) prefs.edit().putString("cert:$pkg", digest).apply()
        else if (pinned != digest) throw SecurityException("$pkg is signed by a different key than before")
    }

    @Suppress("DEPRECATION")
    private fun certDigest(pm: PackageManager, pkg: String): String? {
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        } ?: return null
        return MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    private companion object {
        val ALLOWED = setOf("com.tushar.focusprotocol")
    }
}
