package com.example.service

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.telephony.TelephonyManager
import androidx.work.*
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Import losslessly from the dialer's recording directory selected with SAF. */
object CallArchive {
    fun prefs(c:Context)=c.getSharedPreferences("call_archive",0)
    fun directory(c:Context)=File(c.noBackupFilesDir,"calls").apply { mkdirs() }
    fun schedule(c:Context,uri:Uri?) {
        val wm=WorkManager.getInstance(c)
        val previous=prefs(c).getString("tree",null)
        if(uri!=null) c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        prefs(c).edit().putString("tree",uri?.toString()).apply()
        if(previous!=null && previous!=uri?.toString()) runCatching {
            c.contentResolver.releasePersistableUriPermission(Uri.parse(previous),Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if(uri==null) {
            wm.cancelUniqueWork("recordings")
            wm.cancelUniqueWork("after-call")
        } else {
            wm.enqueueUniquePeriodicWork("recordings",ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<CallImportWorker>(15,TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build()).build())
            refresh(c)
        }
    }
    fun refresh(c:Context,seconds:Long=0) {
        if(!prefs(c).contains("tree")) return
        WorkManager.getInstance(c).enqueueUniqueWork("after-call",ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CallImportWorker>().setInitialDelay(seconds,TimeUnit.SECONDS).build())
    }
    fun label(c:Context,name:String):String {
        val number=Regex("""(?:\+98|0098|98|0)9[0-9]{9}""").find(name)?.value
        return (number?.let { ContactHelper.getContactName(c,it) ?: it }
            ?: name.substringBeforeLast('.').replace('_',' ').take(52))
            .replace(Regex("""[^\p{L}\p{N} +.-]""")," ").trim().ifEmpty { "ناشناس" }
    }
}
class CallEnded:BroadcastReceiver() {
    override fun onReceive(c:Context,i:Intent) {
        if(i.action==TelephonyManager.ACTION_PHONE_STATE_CHANGED &&
            i.getStringExtra(TelephonyManager.EXTRA_STATE)==TelephonyManager.EXTRA_STATE_IDLE)
            CallArchive.refresh(c,12)
    }
}
class CallImportWorker(private val c:Context,p:WorkerParameters):CoroutineWorker(c,p) {
    override suspend fun doWork():ListenableWorker.Result=withContext(Dispatchers.IO) {
        val prefs=CallArchive.prefs(c)
        val path=prefs.getString("tree",null) ?: return@withContext ListenableWorker.Result.success()
        val tree=Uri.parse(path)
        val folder=CallArchive.directory(c)
        val resolver=c.contentResolver
        var count=0
        var errors=0
        try {
            val listing=Docs.buildChildDocumentsUriUsingTree(tree,Docs.getTreeDocumentId(tree))
            resolver.query(listing,arrayOf(Docs.Document.COLUMN_DOCUMENT_ID,Docs.Document.COLUMN_DISPLAY_NAME,
                Docs.Document.COLUMN_SIZE,Docs.Document.COLUMN_LAST_MODIFIED,Docs.Document.COLUMN_MIME_TYPE),null,null,null)!!.use { cursor ->
                val ids=folder.list().orEmpty().map { it.substringAfter('_').substringBefore('_') }.toHashSet()
                while(cursor.moveToNext()) {
                    ensureActive()
                    if(prefs.getString("tree",null)!=path) break
                    val id=cursor.getString(0)
                    val name=cursor.getString(1) ?: continue
                    val size=cursor.getLong(2)
                    val stamp=cursor.getLong(3)
                    val ext=name.substringAfterLast('.',"").lowercase()
                    if(ext !in setOf("mp3","opus","wav","m4a","aac","amr","ogg","3gp","flac","mp4") ||
                        cursor.getString(4)?.startsWith("video/")==true || size<=0 || stamp>System.currentTimeMillis()-5000) continue
                    val uid=UUID.nameUUIDFromBytes("$path/$id/$size/$stamp".toByteArray()).toString()
                    if(uid in ids || prefs.getBoolean("skip-$uid",false)) continue
                    if(folder.usableSpace<size+50_000_000) { errors++;break }
                    val tag=CallArchive.label(c,name)
                    val tmp=File.createTempFile(".record",null,folder)
                    try {
                        val copied=resolver.openInputStream(Docs.buildDocumentUriUsingTree(tree,id))!!.use { input ->
                            tmp.outputStream().use { out -> input.copyTo(out) }
                        }
                        ensureActive()
                        if(copied!=size || prefs.getString("tree",null)!=path) continue
                        val date=stamp.takeIf { it>0 } ?: System.currentTimeMillis()
                        tmp.setLastModified(date)
                        if(tmp.renameTo(File(folder,"${date}_${uid}_$tag.$ext"))) {count++;ids+=uid}
                    } catch(e:CancellationException) { throw e }
                      catch(_:Exception) { errors++ }
                      finally {tmp.delete()}
                }
            }
            prefs.edit().putString("note","$count ضبط جدید • $errors خطا").putLong("updated",System.currentTimeMillis()).apply()
            ListenableWorker.Result.success()
        } catch(e:CancellationException) { throw e }
          catch(_:Exception) {
            prefs.edit().putString("note","دسترسی به پوشه را دوباره برقرار کن").putLong("updated",System.currentTimeMillis()).apply()
            ListenableWorker.Result.failure()
        }
    }
}
