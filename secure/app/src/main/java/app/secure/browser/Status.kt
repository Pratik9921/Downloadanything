package app.secure.browser

import android.app.Activity
import android.content.*
import android.graphics.*
import android.net.Uri
import android.provider.DocumentsContract as DC
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import androidx.lifecycle.lifecycleScope
import java.io.IOException

private data class Status(val uri: Uri,val name: String,val mime: String,val time: Long) {
    val video get()=mime.startsWith("video/")
}
private const val provider = "com.android.externalstorage.documents"
private fun initial(business: Boolean): Uri {
    val path=if(business)"com.whatsapp.w4b/WhatsApp Business" else "com.whatsapp/WhatsApp"
    return DC.buildDocumentUri(provider,"primary:Android/media/$path/Media")
}
private fun scanFolder(c: Context, tree: Uri): List<Status> {
    fun children(id:String): List<Status> {
        val folder = DC.buildChildDocumentsUriUsingTree(tree,id)
        val names = arrayOf(DC.Document.COLUMN_DOCUMENT_ID,DC.Document.COLUMN_DISPLAY_NAME,
            DC.Document.COLUMN_MIME_TYPE,DC.Document.COLUMN_LAST_MODIFIED)
        return c.contentResolver.query(folder,names,null,null,null)?.use { rows ->
            buildList {
                while(rows.moveToNext()) {
                    val file = DC.buildDocumentUriUsingTree(tree,rows.getString(0))
                    add(Status(file,rows.getString(1).orEmpty(),rows.getString(2).orEmpty(),rows.getLong(3)))
                }
            }
        } ?: throw IOException()
    }
    var id=DC.getTreeDocumentId(tree)
    var rows=children(id)
    for (level in listOf("Media",".Statuses")) {
        val folder = rows.firstOrNull { it.name.equals(level,true) && it.mime==DC.Document.MIME_TYPE_DIR }
        if (folder!=null) { id=DC.getDocumentId(folder.uri); rows=children(id) }
    }
    if (!id.substringAfterLast('/').equals(".Statuses",true) &&
        !id.substringAfterLast('/').equals("Statuses",true)) throw IllegalArgumentException()
    return rows.filter { it.video || it.mime.startsWith("image/") }.sortedByDescending(Status::time)
}

@Composable fun StatusPanel(a: BrowserActivity) {
    var business by remember { mutableStateOf(false) }
    var filter by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val key=if(business)"waBusiness" else "wa"
    var tree by remember(key) { mutableStateOf(a.prefs.getString(key,null)) }
    var results by remember(key) { mutableStateOf(emptyList<Status>()) }
    val picked = remember(key) { mutableStateListOf<Status>() }
    var message by remember(key) { mutableStateOf("") }

    fun forget() {
        val other=a.prefs.getString(if(business)"wa" else "waBusiness",null)
        if(tree!=null && tree!=other) runCatching {
            a.contentResolver.releasePersistableUriPermission(Uri.parse(tree!!),Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        a.prefs.edit().remove(key).apply()
        tree=null
        results=emptyList()
        picked.clear()
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val u = result.data?.data
        if (u!=null && result.resultCode==Activity.RESULT_OK) {
            try {
                a.contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (tree!=u.toString()) forget()
                a.prefs.edit().putString(key,u.toString()).apply()
                tree=u.toString()
                reload++
            } catch (_: Exception) { a.say("Could not remember this folder. Choose Media again.") }
        }
    }
    fun choose() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DC.EXTRA_INITIAL_URI,initial(business))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
        runCatching { folder.launch(i) }.onFailure { a.say("No system folder picker available") }
    }
    LaunchedEffect(tree,reload,a.folderRefresh) {
        val root=tree ?: return@LaunchedEffect
        message="Checking saved folder…"
        try {
            results=withContext(Dispatchers.IO) { scanFolder(a,Uri.parse(root)) }
            picked.retainAll(results.toSet())
            message=if(results.isEmpty()) "No cached statuses yet. View a photo or video in WhatsApp and return here." else ""
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            results=emptyList()
            message="Status folder unavailable. Choose Media or .Statuses again."
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Heading("Status saver")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("WhatsApp","WA Business").forEachIndexed { i,label ->
                FilterChip(selected=business==(i==1),onClick={business=i==1},label={Text(label)},enabled=!saving)
            }
        }
        if (tree==null) {
            Text("Select the WhatsApp Media folder once. If hidden folders are visible, you can choose .Statuses instead.",
                color=Silver,modifier=Modifier.padding(vertical=12.dp))
            Text(initial(business).lastPathSegment.orEmpty().removePrefix("primary:"),fontSize=13.sp,color=Mint)
            Spacer(Modifier.height(20.dp))
            Action("Choose folder",Icons.Rounded.FolderOpen,Modifier.fillMaxWidth()) { choose() }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically) {
                listOf("All","Videos","Photos").forEachIndexed { i,label ->
                    TextButton(onClick={filter=i},contentPadding=PaddingValues(5.dp)){Text(label,color=if(filter==i) Mint else Silver)}
                }
                Spacer(Modifier.weight(1f))
                Glyph(Icons.Rounded.Refresh,"Refresh"){reload++}
                Glyph(Icons.Rounded.FolderOpen,"Change folder"){choose()}
            }
            if (message.isNotBlank()) Text(message,color=Silver,modifier=Modifier.padding(bottom=12.dp))
            val visible=results.filter { filter==0 || it.video==(filter==1) }
            if (visible.isNotEmpty()) {
                Text("Tap to preview · tick to select",color=Silver,fontSize=13.sp,modifier=Modifier.padding(bottom=10.dp))
                LazyVerticalGrid(GridCells.Fixed(3),Modifier.weight(1f,fill=false),horizontalArrangement=Arrangement.spacedBy(7.dp),
                    verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    items(visible,key={it.uri.toString()}) { s ->
                        val bitmap by produceState<Bitmap?>(null,s) {
                            value = withContext(Dispatchers.IO) {
                                runCatching { a.contentResolver.loadThumbnail(s.uri,Size(260,260),null) }.getOrNull()
                            }
                        }
                        Box(Modifier.aspectRatio(.86f).clip(Round).background(Surface2).clickable { openMedia(a,s.uri,s.mime,false) }) {
                            bitmap?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
                            if (bitmap==null || s.video) Icon(if(s.video)Icons.Rounded.PlayCircle else Icons.Rounded.Image,
                                "Preview",tint=White,modifier=Modifier.size(30.dp).align(Alignment.Center))
                            Checkbox(s in picked,{ if(it)picked.add(s) else picked.remove(s) },
                                modifier=Modifier.align(Alignment.TopEnd),enabled=!saving)
                        }
                    }
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={forget()},enabled=!saving) { Text("Disconnect",color=Silver) }
                Spacer(Modifier.weight(1f))
                Action(if(saving)"Saving…" else "Save ("+picked.size+")", Icons.Rounded.FileDownload,
                    enabled=picked.isNotEmpty() && !saving) {
                    val paths=picked.toList()
                    saving=true
                    a.lifecycleScopeForStatus(paths) { n ->
                        saving=false
                        picked.clear()
                        a.say("$n of "+paths.size+" saved to Gallery")
                    }
                }
            }
        }
    }
}
private fun BrowserActivity.lifecycleScopeForStatus(items: List<Status>, done:(Int)->Unit) {
    lifecycleScope.launch {
        val count=withContext(Dispatchers.IO) {
            items.count { s ->
                runCatching {
                    saveToPhone(s.name.substringAfterLast('/').trimStart('.'),s.mime,true) { output ->
                        val input=contentResolver.openInputStream(s.uri) ?: throw IOException()
                        input.use { if (it.copyTo(output)==0L) throw IOException() }
                    }
                }.isSuccess
            }
        }
        done(count)
    }
}
