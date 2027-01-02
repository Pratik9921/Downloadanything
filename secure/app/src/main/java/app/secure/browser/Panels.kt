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
                if (p?.engine!=null || (p==null && !a.light)) {
                    Heading("uBlock Origin",if (p==null) "Built into normal tabs" else Uri.parse(p.url).host.orEmpty())
                    Text(when {
                        p==null -> "New normal tabs use Firefox’s GeckoView with uBlock Origin. Private and proxy tabs use WebView protection."
                        p.engineError -> "Extension startup failed. Use browser settings to change engines."
                        !p.engineReady -> "Starting uBlock Origin…"
                        else -> "Manage this site with the extension. Some video ads may still play."
                    },color=Silver,lineHeight=21.sp)
                    if(p?.engineReady==true) {
                        Spacer(Modifier.height(16.dp))
                        Action("Open uBlock Origin",Icons.Rounded.VerifiedUser,Modifier.fillMaxWidth()) {
                            p.engine?.openControls()
                        }
                        Entry(Icons.Rounded.Tune,"Filter lists and settings") { p.engine?.popup(true) }
                    }
                    Entry(Icons.Rounded.Security,"Browser settings") { a.panel=Panel.PRIVACY }
                    return@Column
                }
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
                    Caption(maxOf(p.displayedHits,p.hits.get()).toString()+" requests blocked in this tab")
                    Text("Hidden banners are separate from this count. Some ads inside a video may still play.",
                        color=Silver,fontSize=13.sp)
                    Entry(Icons.Rounded.Security,if(p.filtering)"Turn off for this site" else "Enable for this site","Reload this page") { a.toggleSite(p) }
                }
                Entry(Icons.Rounded.Tune,"Privacy settings") { a.panel=Panel.PRIVACY }
            }
            Panel.PRIVACY -> {
                Heading("Privacy", "HTTPS only. Third-party cookies, camera, microphone and location are disabled. No app analytics.")
                if (a.normal) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end=12.dp,top=12.dp,bottom=12.dp)) {
                            Text("uBlock Origin for new tabs",fontWeight=FontWeight.SemiBold)
                            Text(if(a.light) "WebView with basic shield" else "GeckoView · separate site logins",
                                fontSize=13.sp,color=Silver)
                        }
                        Switch(checked=!a.light,onCheckedChange={a.useLight(!it)})
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end=12.dp,top=10.dp,bottom=14.dp)) {
                            Text("Background playback",fontWeight=FontWeight.SemiBold)
                            Text("Keep audio playing when you leave Secure. Some sites pause playback.",
                                fontSize=13.sp,color=Silver)
                        }
                        Switch(checked=a.background,onCheckedChange=a::allowBackground)
                    }
                    var remember by remember { mutableStateOf(a.prefs.getBoolean("historyOn",false)) }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text("Save history on this phone",Modifier.weight(1f))
                        Switch(remember,onCheckedChange={
                            remember=it
                            a.prefs.edit().putBoolean("historyOn",it).apply()
                            if (!it) { a.history.clear(); a.persist("history",a.history) }
                        })
                    }
                    Entry(Icons.AutoMirrored.Rounded.ManageSearch,"Search with Google","Only submitted searches are sent") { a.go(Policy.google,true) }
                    var ask by remember { mutableStateOf(false) }
                    Entry(Icons.Rounded.DeleteOutline,"Clear browsing data","Close normal tabs, remove cookies, web storage and local history") { ask=true }
                    if(ask) AlertDialog(onDismissRequest={ask=false},title={Text("Clear browsing data?")},
                        text={Text("This signs you out of sites in normal tabs. Your bookmarks and downloads stay.")},confirmButton={
                            TextButton(onClick={
                                (a.current?.surface as? android.webkit.WebView)?.clearCache(true)
                                GeckoEngine.clear(a)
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
            Panel.MEDIA -> if (p!=null && a.canSave) MediaOptions(a,p)
            Panel.PROXY -> {
                val saved=a.prefs.getString("server","").orEmpty()
                var server by remember { mutableStateOf(saved) }
                var query by remember { mutableStateOf(a.pendingProxy) }
                Heading("Proxy tab","Use a trusted HTTP proxy for this tab and its downloads.")
                OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,
                    label={Text("Google search or page URL")})
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(server,{server=it},modifier=Modifier.fillMaxWidth(),singleLine=true,
                    label={Text("Host and port")},placeholder={Text("proxy.example.org:8080")},
                    isError=server.isNotBlank() && Policy.proxy(server)==null)
                Text(if (server.isNotBlank() && Policy.proxy(server)==null)
                    "Enter host:port without a password or path." else
                    "Search alone won’t change your region. This tab needs your own proxy server. Some sites still restrict access.",
                    color=Silver,fontSize=14.sp,lineHeight=20.sp,modifier=Modifier.padding(vertical=14.dp))
                Action(if(query.isBlank()) "Google via proxy" else "Open via proxy",Icons.Rounded.Public,
                    Modifier.fillMaxWidth(),enabled=Policy.proxy(server)!=null) {a.launchProxy(query,server)}
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick={a.go(query.ifBlank { Policy.google },true)},
                    modifier=Modifier.fillMaxWidth().height(50.dp)) {
                    Text(if(query.isBlank())"Google without proxy" else "Open without proxy")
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
    android.app.AlertDialog.Builder(a).setTitle("Secure credits").setMessage(text).setPositiveButton("Done",null).show()
}

@Composable private fun MediaOptions(a: BrowserActivity,p: Page) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val items = p.media.toList().sortedWith(compareBy<Media> { !it.detail.startsWith("Playing") }.thenBy { it.list }.thenBy { it.audio })
    val direct = items.filter { it.savable }
    var url by remember(p) { mutableStateOf("") }
    val selected = direct.firstOrNull { it.url==url } ?: direct.firstOrNull()
    Heading("Download",p.title.take(110))
    if (a.proxy) Text("Proxy connection",color=Sky,fontSize=13.sp)
    if (direct.isEmpty()) {
        val yt=Policy.isYouTube(Uri.parse(p.url).host)
        if (p.scanning) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Checking this page…",modifier=Modifier.padding(vertical=14.dp))
        } else {
            Text(when {
                yt && p.siteAction -> "Use YouTube’s Download button for offline viewing. YouTube decides which videos are eligible and keeps the copy in the app."
                p.scanIssue==Discovery.Issue.TIMEOUT -> "The page took too long to respond. Let it finish loading, then check again."
                p.scanIssue==Discovery.Issue.NETWORK -> "The site didn’t return the video details. Check your connection and try again."
                p.scanIssue==Discovery.Issue.INCOMPLETE -> "Secure couldn’t verify this page. Reload it once and check again."
                yt && !Policy.theaterPage(p.url) -> "Open a video or Short first, then tap Download."
                yt && p.scanIssue==Discovery.Issue.UNAVAILABLE -> "YouTube didn’t make a downloadable file available. Check the video’s offline options in YouTube."
                yt -> "No supported file found for this video. In YouTube, look for Download under the video or in More. Offline copies stay in YouTube."
                items.isNotEmpty() -> "This player uses separate DASH tracks. Secure can save direct files and compatible HLS videos."
                p.hasPlayer -> "A player is visible, but the site has not offered a complete media file."
                else -> "No media found. Start the video, then check again or paste a direct file link."
            },color=Silver,fontSize=15.sp,lineHeight=22.sp)
            Spacer(Modifier.height(16.dp))
            if (yt && p.siteAction) {
                Action("Download in YouTube",Icons.Rounded.SmartDisplay,Modifier.fillMaxWidth()) { a.siteDownload(p) }
            }
            if (yt && a.normal) {
                Action("Open in YouTube",Icons.Rounded.SmartDisplay,Modifier.fillMaxWidth()) {
                    val open=Intent(Intent.ACTION_VIEW,Uri.parse(p.url)).setPackage("com.google.android.youtube")
                    runCatching { a.startActivity(open); a.panel=null }.onFailure { a.say("YouTube app unavailable") }
                }
                Entry(Icons.Rounded.VideoLibrary,"My uploads","Open YouTube Studio") {
                    val open=Intent(Intent.ACTION_VIEW,Uri.parse("https://studio.youtube.com/")).setPackage("com.google.android.apps.youtube.creator")
                    runCatching { a.startActivity(open);a.panel=null }.onFailure { a.go("https://studio.youtube.com/",true) }
                }
            }
            val reload=p.scanIssue==Discovery.Issue.INCOMPLETE
            OutlinedButton(onClick={if(reload){a.panel=null;p.reload()}else a.scan(p,true)},modifier=Modifier.fillMaxWidth()) {
                Text(if(reload)"Reload page" else "Check again")
            }
        }
        if(!p.scanning)Entry(Icons.Rounded.ContentPaste,"Paste a direct file link","HTTPS video, audio or HLS") {
            val clip=a.getSystemService(android.content.ClipboardManager::class.java).primaryClip
            val s=if(clip!=null && clip.itemCount>0)clip.getItemAt(0)?.text?.toString().orEmpty().trim() else ""
            val item=Policy.media(s)
            if(item==null || !item.savable)a.say("Copy a direct HTTPS media link first")
            else { a.go(item.url,true);a.current?.takeIf{it!==p}?.let{a.showMedia(it)} }
        }
        TextButton(onClick={a.panel=Panel.DOWNLOADS}) { Text("My downloads") }
        return
    }
    if(selected!=null) {
        fun start(asMp3:Boolean) {
            if (Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)
                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            Transfers.add(a,p,selected,asMp3)
        }
        val paired=selected.companionAudio.isNotBlank()
        val subtitle=listOf(selected.ext.uppercase(),selected.detail,if(paired)"Audio included" else "").filter{it.isNotBlank()}.joinToString(" · ")
        Text(subtitle,color=accent,fontSize=14.sp,fontWeight=FontWeight.Medium,modifier=Modifier.padding(bottom=9.dp))
        Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Action(if(selected.audio)"Save audio" else "Save video",Icons.Rounded.FileDownload,Modifier.weight(1.6f)) { start(false) }
            if (selected.ext!="mp3") OutlinedButton(onClick={start(true)},modifier=Modifier.height(50.dp).weight(1f),
                shape=RoundedCornerShape(16.dp)) { Text("MP3") }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick={a.panel=Panel.DOWNLOADS}) { Text("My downloads") }
            if(!paired)TextButton(onClick={
                a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Media link",selected.url))
                a.say("Link copied")
            }) { Text("Copy direct link") }
        }
        Text(if(selected.list) "Clear HLS only. Saved as TS or MP4. A paused HLS file restarts." else "Save only media you have permission to download.",color=Silver,fontSize=12.sp)
    }
    Caption(if (direct.size>1) "Quality and format" else "Source")
    direct.forEachIndexed { index, m ->
        Row(Modifier.fillMaxWidth().padding(bottom=8.dp).clip(Round)
            .background(if (m==selected) accent.copy(.11f) else Surface2).clickable { url=m.url }
            .padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(if (m.audio) Icons.Rounded.MusicNote else Icons.Rounded.Movie,null,tint=accent)
            Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                Text(if(m.list)"HLS video · best available" else m.ext.uppercase()+"   "+m.detail.ifEmpty { "Source " + (index+1) },fontWeight=FontWeight.SemiBold)
                Text(if(m.companionAudio.isNotBlank()) "Video + audio · MP4" else Uri.parse(m.url).host.orEmpty(),color=Silver,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            RadioButton(m==selected,onClick={url=m.url})
        }
    }
    if(p.siteAction)Entry(Icons.Rounded.SmartDisplay,"YouTube offline","Use the site’s Download option") { a.siteDownload(p) }
}

@Composable private fun Downloads(a: BrowserActivity) {
    var removing by remember { mutableStateOf<JobInfo?>(null) }
    Column {
        Heading("Downloads", if(Transfers.rows.isEmpty())"Tap Download at the bottom of a video page." else "On this phone · Downloads/Secure")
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
