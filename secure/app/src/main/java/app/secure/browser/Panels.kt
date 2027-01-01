package app.secure.browser

import android.content.*
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable fun Heading(name: String, sub: String = "") {
    Text(name,fontWeight=FontWeight.Bold,fontSize=24.sp,letterSpacing=(-0.6).sp)
    if (sub.isNotBlank()) Text(sub,color=Silver,fontSize=14.sp,lineHeight=20.sp,
        modifier=Modifier.padding(top=7.dp,bottom=10.dp))
    Spacer(Modifier.height(10.dp))
}

@Composable fun PanelBody(a: BrowserActivity, panel: Panel) {
    val p = a.current
    if (panel==Panel.STATUS) { StatusPanel(a); return }
    if (panel==Panel.DOWNLOADS) { Downloads(a); return }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        when (panel) {
            Panel.TABS -> {
                Heading("Open tabs",if (a.pages.isEmpty()) "No tabs open" else "")
                a.pages.forEach { page ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Entry(if(page===p) Icons.Rounded.RadioButtonChecked else Icons.Rounded.Language,
                                page.title.ifBlank { "Web page" },Uri.parse(page.url).host.orEmpty()) { a.select(page) }
                        }
                        Glyph(Icons.Rounded.Close,"Close tab") { a.close(page) }
                    }
                }
                Action("New tab",Icons.Rounded.Add,Modifier.fillMaxWidth()) { a.select(null) }
            }
            Panel.SAVED, Panel.HISTORY -> {
                val bookmarks=panel==Panel.SAVED
                val list = if (bookmarks) a.saved else a.history
                val key = if (bookmarks) "saved" else "history"
                Heading(if(bookmarks)"Bookmarks" else "History",when {
                    !a.normal -> "Unavailable in this session."
                    !bookmarks && !a.prefs.getBoolean("historyOn",false) -> "Browsing history is off."
                    list.isEmpty() -> "No pages here yet."
                    else -> ""
                })
                list.forEach { link ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Entry(Icons.Rounded.Language,link.title,Uri.parse(link.url).host.orEmpty()) { a.go(link.url,true) } }
                        Glyph(Icons.Rounded.Close,"Remove") { list.remove(link); a.persist(key,list) }
                    }
                }
                if (!bookmarks && list.isNotEmpty()) TextButton(onClick={list.clear(); a.persist(key,list)}) { Text("Clear history") }
            }
            Panel.SHIELD -> {
                Heading("Site shield",if(p==null)"Blocks known ad and tracker requests in this browser."
                else Uri.parse(p.url).host.orEmpty())
                Row(Modifier.fillMaxWidth().clip(Round).background(accent.copy(.08f)).padding(16.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VerifiedUser,null,tint=accent,modifier=Modifier.size(32.dp))
                    Column(Modifier.padding(start=14.dp)) {
                        Text(if (a.shieldReady) "Brave adblock-rust" else "Basic domain list",fontWeight=FontWeight.SemiBold)
                        Text("Bundled rules · no remote scripts",color=Silver,fontSize=13.sp)
                    }
                }
                if (p!=null) {
                    Caption(p.hits.get().toString()+" blocked in this tab")
                    Entry(Icons.Rounded.Security,if(p.filtering)"Turn off for this site" else "Enable for this site","Reload this page") { a.toggleSite(p) }
                }
                Entry(Icons.Rounded.Tune,"Privacy settings") { a.panel=Panel.PRIVACY }
            }
            Panel.PRIVACY -> {
                Heading("Privacy", "HTTPS only. Third-party cookies, camera, microphone and location are disabled. No app analytics.")
                if (a.normal) {
                    var remember by remember { mutableStateOf(a.prefs.getBoolean("historyOn",false)) }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text("Save history on this phone",Modifier.weight(1f))
                        Switch(remember,onCheckedChange={
                            remember=it
                            a.prefs.edit().putBoolean("historyOn",it).apply()
                            if (!it) { a.history.clear(); a.persist("history",a.history) }
                        })
                    }
                    Entry(Icons.AutoMirrored.Rounded.ManageSearch,"Search with DuckDuckGo","Only submitted searches are sent") { a.go("https://duckduckgo.com/",true) }
                    var ask by remember { mutableStateOf(false) }
                    Entry(Icons.Rounded.DeleteOutline,"Clear browsing data","Close normal tabs, remove cookies, web storage and local history") { ask=true }
                    if(ask) AlertDialog(onDismissRequest={ask=false},title={Text("Clear browsing data?")},
                        text={Text("This signs you out of sites in normal tabs. Your bookmarks and downloads stay.")},confirmButton={
                            TextButton(onClick={
                                a.current?.view?.clearCache(true)
                                a.pages.toList().forEach(a::close)
                                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                                android.webkit.WebStorage.getInstance().deleteAllData()
                                a.history.clear(); a.persist("history",a.history)
                                a.panel=null
                            }) { Text("Clear",color=Danger) }
                        },dismissButton={TextButton(onClick={ask=false}){Text("Cancel")}})
                }
                Text("Private browsing separates site data. It does not hide your IP. A proxy routes web requests through a server you choose. Other device traffic stays outside the browser.",
                    color=Silver,modifier=Modifier.padding(vertical=12.dp),fontSize=14.sp)
                Entry(Icons.Rounded.Info,"Open-source credits") { a.panel=null; credits(a) }
            }
            Panel.MEDIA -> if (p!=null && a.normal) MediaOptions(a,p)
            Panel.PROXY -> {
                var server by remember { mutableStateOf(a.prefs.getString("server","").orEmpty()) }
                Heading("Proxy tab","Use an HTTP proxy you trust. Normal tabs keep their current connection. No proxy is provided.")
                OutlinedTextField(server,{server=it},modifier=Modifier.fillMaxWidth(),singleLine=true,
                    label={Text("Host and port")},placeholder={Text("proxy.example.org:8080")})
                Text("No direct fallback. No downloads in this window. This setting does not protect other apps or guarantee anonymity.",
                    color=Silver,fontSize=14.sp,modifier=Modifier.padding(vertical=15.dp))
                Action("Open proxy tab",Icons.Rounded.Public,Modifier.fillMaxWidth(),Policy.proxy(server)!=null) {
                    a.prefs.edit().putString("server",server.trim()).apply()
                    a.startActivity(Intent(a,ProxyActivity::class.java).putExtra("server",server.trim()).putExtra("page",a.pendingProxy))
                    a.panel=null
                }
            }
            Panel.SHORTCUT -> {
                var title by remember { mutableStateOf("") }
                var address by remember { mutableStateOf("") }
                Heading("Add shortcut","Long press a shortcut on the start page to remove it.")
                OutlinedTextField(title,{title=it.take(25)},label={Text("Name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(address,{address=it},label={Text("Web address")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                Action("Add to start page",Icons.Rounded.Add,Modifier.fillMaxWidth(),title.isNotBlank() && address.isNotBlank()) {
                    Policy.address(address)?.let {
                        a.dials.add(Link(title.trim(),it)); a.persist("dials",a.dials); a.panel=null
                    } ?: a.say("Enter a valid site")
                }
            }
            else -> Unit
        }
    }
}

fun credits(a: BrowserActivity) {
    val text = a.assets.open("SecureCredits.txt").bufferedReader().use { it.readText() }
    android.app.AlertDialog.Builder(a).setTitle("Secure 8.0").setMessage(text).setPositiveButton("Done",null).show()
}

@Composable private fun MediaOptions(a: BrowserActivity,p: Page) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val items = p.media.toList().sortedWith(compareBy<Media> { it.list }.thenBy { it.audio })
    val direct = items.filterNot { it.list }
    var url by remember(p) { mutableStateOf("") }
    val selected = direct.firstOrNull { it.url==url } ?: direct.firstOrNull()
    Heading("Save media",p.title.take(110))
    if (direct.isEmpty()) {
        Text(if(items.isEmpty()) "No direct media link found on this page. Some sites expose only a player or protected streams."
        else "This page uses streaming playlists. This preview saves direct video and audio files.",
            color=Silver,fontSize=15.sp,lineHeight=22.sp)
        Spacer(Modifier.height(16.dp))
        Action("Scan page again",Icons.Rounded.Refresh,Modifier.fillMaxWidth()) { a.scan(p) }
        return
    }
    Caption("Available files")
    direct.forEachIndexed { index, m ->
        Row(Modifier.fillMaxWidth().padding(bottom=8.dp).clip(Round)
            .background(if (m==selected) accent.copy(.11f) else Surface2).clickable { url=m.url }
            .padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(if (m.audio) Icons.Rounded.MusicNote else Icons.Rounded.Movie,null,tint=accent)
            Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                Text(m.ext.uppercase()+"   "+m.detail.ifEmpty { "Source " + (index+1) },fontWeight=FontWeight.SemiBold)
                Text(Uri.parse(m.url).host.orEmpty(),color=Silver,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            RadioButton(m==selected,onClick={url=m.url})
        }
    }
    if(selected!=null) {
        fun start(asMp3:Boolean) {
            if (Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)
                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            Transfers.add(a,p,selected,asMp3)
        }
        Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Action("Download",Icons.Rounded.FileDownload,Modifier.weight(1.6f)) { start(false) }
            if (selected.ext!="mp3") OutlinedButton(onClick={start(true)},modifier=Modifier.height(50.dp).weight(1f),
                shape=RoundedCornerShape(16.dp)) { Text("MP3") }
        }
        TextButton(onClick={
            a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Media link",selected.url))
            a.say("Link copied")
        }) { Text("Copy direct link") }
        Text("Save only media you have permission to download. Links may expire. Temporary storage is needed while saving.",color=Silver,fontSize=12.sp)
    }
}

@Composable private fun Downloads(a: BrowserActivity) {
    var removing by remember { mutableStateOf<JobInfo?>(null) }
    Column {
        Heading("Downloads", if(Transfers.rows.isEmpty())"Use the download arrow on a page with a direct media file." else "On this phone · Downloads/Secure")
        LazyColumn(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            items(Transfers.rows,key={it.id}) { j ->
                Column(Modifier.fillMaxWidth().clip(Round).background(Surface2).padding(14.dp)) {
                    Text(j.name,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                    if (j.running) {
                        Spacer(Modifier.height(9.dp))
                        if(j.total>0) LinearProgressIndicator(progress={(j.bytes.toDouble()/j.total).coerceIn(0.0,1.0).toFloat()},modifier=Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(j.status,color=accent,fontSize=13.sp)
                            if (j.bytes>0 && j.uri.isEmpty()) Text(a.pretty(j.bytes)+(if(j.total>0)" / "+a.pretty(j.total) else "")+
                                if(j.speed>0)" · "+a.pretty(j.speed)+"/s" else "",color=Silver,fontSize=12.sp)
                        }
                        if (j.uri.isNotEmpty()) {
                            Glyph(Icons.Rounded.PlayArrow,"Open") { openMedia(a,Uri.parse(j.uri),j.mime,false) }
                            Glyph(Icons.Rounded.Share,"Share") { openMedia(a,Uri.parse(j.uri),j.mime,true) }
                        } else if (j.running || j.queued) Glyph(Icons.Rounded.Pause,"Pause"){Transfers.pause(j)}
                        else Glyph(Icons.Rounded.PlayArrow,"Resume"){Transfers.resume(a,j)}
                        if (!j.running) Glyph(Icons.Rounded.DeleteOutline,"Remove",Silver){ removing=j }
                    }
                }
            }
        }
    }
    removing?.let { j ->
        AlertDialog(onDismissRequest={removing=null},title={Text(if(j.uri.isEmpty()) "Cancel download?" else "Remove download?")},
            text={Text(j.name)},confirmButton={TextButton(onClick={Transfers.remove(a,j,true);removing=null}) {Text("Delete file",color=Danger)}},
            dismissButton={Row {
                if (j.uri.isNotEmpty()) TextButton(onClick={Transfers.remove(a,j,false);removing=null}) {Text("Keep file")}
                TextButton(onClick={removing=null}) {Text("Back")}
            }})
    }
}
fun openMedia(c: BrowserActivity, uri: Uri, type: String, share: Boolean) {
    val i = if (share) Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM,uri)
        else Intent(Intent.ACTION_VIEW).setDataAndType(uri,type)
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { c.startActivity(if(share) Intent.createChooser(i,"Share file") else i) }
        .onFailure { c.say("Open this file in your Files app") }
}
