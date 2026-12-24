package com.portist.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.portist.core.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/* ملفات يخرجها التطبيق: تُجهَّز في مجلد مؤقت، ثم تُشارك أو تُحفظ في «التنزيلات» */

suspend fun draftFiles(ctx: Context, list: List<Pair<String, String>>): List<File> = withContext(Dispatchers.IO) {
    val dir = File(papers(ctx), "out").apply { deleteRecursively(); mkdirs() }
    try { list.map { (n, s) -> File(dir, n).apply { writeText(s) } } } catch (_: java.io.IOException) { throw ApiException("لا مساحة كافية لتجهيز الملف") }
}
private fun zipped(files: List<File>): File = File(files[0].parentFile, files[0].name.substringBefore('-') + "-files.zip").also { z -> ZipOutputStream(z.outputStream()).use { o -> files.forEach { f -> o.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(o) }; o.closeEntry() } } }

/** يحفظ مباشرة في «التنزيلات» منذ أندرويد 10؛ وما قبله يسأل عن المكان، وتُضم الملفات المتعددة في ملف واحد */
@Composable fun rememberSaver(model: AppModel): suspend (List<File>, String) -> Unit {
    val ctx = LocalContext.current; var wait by remember { mutableStateOf<File?>(null) }
    suspend fun copy(f: File, u: Uri) = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(u, "wt")!!.use { o -> f.inputStream().use { it.copyTo(o) } } }.isSuccess }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> val f = wait; wait = null; if (u != null && f != null) model.act { model.say(if (copy(f, u)) "حُفظ الملف" else "تعذر حفظ الملف في هذا المكان") } }
    return { files, mime ->
        if (Build.VERSION.SDK_INT < 29) { val f = if (files.size == 1) files[0] else withContext(Dispatchers.IO) { zipped(files) }; wait = f; try { ask.launch(f.name) } catch (_: android.content.ActivityNotFoundException) { model.say("لا يوجد تطبيق ملفات على هذا الجهاز") } }
        else {
            var n = 0
            for (f in files) {
                val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Portist") }
                val u = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) }.getOrNull() } ?: break
                if (copy(f, u)) n++ else { withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.delete(u, null, null) } }; break }
            }
            model.say(if (n == files.size) "${if (n == 1) "حُفظ الملف" else counted(n, "", "حُفظ ملفان", "ملفات حُفظت", "ملفاً حُفظ")} في التنزيلات، مجلد Portist" else "تعذر الحفظ. تحقق من مساحة الجهاز")
        }
    }
}
