package app.secure.browser

import android.content.*
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import kotlin.math.roundToInt
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

val Ink = Color(0xFF0A0E14)
val Surface1 = Color(0xFF131A24)
val Surface2 = Color(0xFF1C2735)
val Line = Color(0xFF253244)
val Silver = Color(0xFFA7B6C9)
val Mint = Color(0xFF00D4AA)
val Sky = Color(0xFF50C6FF)
val Violet = Color(0xFFAF99FF)
val White = Color(0xFFF6FAFF)
val Danger = Color(0xFFFF8F8C)
val Round = RoundedCornerShape(20.dp)
val accent: Color @Composable get() = MaterialTheme.colorScheme.primary
val BrowserActivity.hue: Color get() = when(mode) {
    Mode.PRIVATE -> Violet
    Mode.PROXY -> Sky
    Mode.NORMAL -> Mint
}
@Composable fun Glyph(icon: ImageVector, label: String, color: Color = White, action: () -> Unit) {
    IconButton(onClick=action) { Icon(icon,label,tint=color,modifier=Modifier.size(23.dp)) }
}
@Composable fun Caption(text: String) {
    Text(text.uppercase(),fontSize=11.sp,letterSpacing=1.6.sp,color=Silver,fontWeight=FontWeight.SemiBold,
        modifier=Modifier.padding(vertical=12.dp))
}
@Composable fun Entry(icon: ImageVector, title: String, sub: String="", action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick=action)
        .padding(horizontal=10.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,tint=accent,modifier=Modifier.size(22.dp))
        Column(Modifier.padding(horizontal=14.dp).weight(1f)) {
            Text(title,color=White,fontSize=16.sp,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub,color=Silver,fontSize=13.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=Silver,modifier=Modifier.size(18.dp))
    }
}
@Composable fun Action(title: String, icon: ImageVector, modifier: Modifier=Modifier, enabled: Boolean=true, click:()->Unit) {
    Button(click,modifier.heightIn(min=50.dp),enabled=enabled,shape=RoundedCornerShape(16.dp),
        contentPadding=PaddingValues(14.dp,11.dp)) {
        Icon(icon,null,modifier=Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(title,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
    }
}
@Composable fun Brand(size: Int = 40) {
    val hue = accent
    Canvas(Modifier.size(size.dp)) {
        val w = this.size.width
        val path = Path().apply {
            moveTo(w*.5f,0f);lineTo(w*.94f,w*.16f);lineTo(w*.94f,w*.43f)
            cubicTo(w*.94f,w*.69f,w*.8f,w*.86f,w*.5f,w)
            cubicTo(w*.2f,w*.86f,w*.06f,w*.69f,w*.06f,w*.43f)
            lineTo(w*.06f,w*.16f);close()
        }
        drawPath(path,Brush.linearGradient(listOf(hue,if (hue==Mint) Sky else Violet)))
        drawPath(Path().apply {
            moveTo(w*.4f,w*.28f);lineTo(w*.7f,w*.47f);lineTo(w*.4f,w*.67f);close()
        },Ink)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun SecureBrowser(a: BrowserActivity) {
    MaterialTheme(colorScheme=darkColorScheme(primary=a.hue, onPrimary=Ink, secondary=Sky,
        background=Ink, surface=Surface1, surfaceContainer=Surface2, onSurface=White, onBackground=White,
        outline=Line, onSurfaceVariant=Silver, error=Danger)) {
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val page = a.current
        val full = a.full
        val immersive=page?.immersive==true
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        BackHandler(enabled=full!=null || drawer.isOpen || page!=null || a.panel!=null) {
            when {
                a.extension!=null -> a.dismissExtension()
                full!=null || immersive -> a.exitVideo()
                drawer.isOpen -> scope.launch { drawer.close() }
                a.panel!=null -> a.panel=null
                page!=null && page.canBack() -> page.back()
                page!=null && !a.normal -> a.close(page)
                else -> a.select(null)
            }
        }
        fun hideDrawer() { scope.launch { drawer.close() } }
        fun showDrawer() { focus.clearFocus(); keyboard?.hide(); scope.launch { drawer.open() } }
        Surface(modifier=Modifier.fillMaxSize(),color=Ink,contentColor=White) {
            ModalNavigationDrawer(drawerState=drawer,gesturesEnabled=full==null && a.ready && (page==null || drawer.isOpen),
                drawerContent={
                    ModalDrawerSheet(drawerContainerColor=Surface1, modifier=Modifier.width(310.dp)) {
                        SideMenu(a,::hideDrawer)
                    }
                }) {
                Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                    if (a.ready) {
                        if (page == null) {
                            Box(Modifier.weight(1f)) { StartPage(a) }
                        } else {
                            if(!immersive) Row(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=3.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Glyph(Icons.Rounded.Menu,"Menu",action=::showDrawer)
                                Box(Modifier.weight(1f)) { key(page) { Search(a,page) } }
                                ShieldButton(a,page)
                            }
                            if (!a.normal) ModeLabel(a)
                            if (!immersive && page.progress in 1..99) LinearProgressIndicator(progress={page.progress/100f},
                                modifier=Modifier.fillMaxWidth().height(2.dp),trackColor=Surface1)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                key(page.surface) {
                                    AndroidView(factory={
                                        (page.surface.parent as? ViewGroup)?.removeView(page.surface)
                                        page.surface
                                    }, modifier=Modifier.fillMaxSize())
                                }
                                if(page.engine!=null && !page.engineReady && !page.engineError) {
                                    Column(Modifier.fillMaxSize().background(Ink),horizontalAlignment=Alignment.CenterHorizontally,
                                        verticalArrangement=Arrangement.Center){
                                        CircularProgressIndicator(Modifier.size(28.dp),strokeWidth=2.dp)
                                        Text("Starting uBlock Origin…",modifier=Modifier.padding(16.dp),color=Silver)
                                    }
                                }
                                if (page.failure) Failure(a,page)
                                if (!immersive && a.canSave && !page.failure && (page.engine==null || page.engineReady))
                                    key(page) { DownloadArrow(a,page) }
                            }
                        }
                        if (!immersive && a.canSave) Transfers.active?.let { job ->
                            Row(Modifier.fillMaxWidth().background(Surface2).clickable { a.panel=Panel.DOWNLOADS }
                                .padding(14.dp,10.dp),verticalAlignment=Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Downloading,null,tint=Mint)
                                Text(job.name,Modifier.weight(1f).padding(horizontal=10.dp),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=13.sp)
                                Text(if(job.speed>0) a.pretty(job.speed)+"/s" else job.status,color=Mint,fontSize=12.sp)
                            }
                        }
                        if(!immersive) {
                            HorizontalDivider(color=Line.copy(.65f))
                            NavBar(a,page,::showDrawer)
                        }
                    } else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                        if (a.problem.isEmpty()) CircularProgressIndicator()
                        else Column(Modifier.padding(32.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                            Brand()
                            Text(a.problem,fontSize=18.sp)
                            Action("Go back",Icons.AutoMirrored.Rounded.ArrowBack) { a.finish() }
                        }
                    }
                }
            }
            if (full != null) Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory={full}, modifier=Modifier.fillMaxSize())
            }
            val extension=a.extension
            if(extension!=null && page?.engine!=null) key(extension) {
                ModalBottomSheet(onDismissRequest={a.dismissExtension()},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
                    containerColor=Surface1,contentColor=White,dragHandle=null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp), verticalAlignment=Alignment.CenterVertically){
                        Text("uBlock Origin",fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                        Glyph(Icons.Rounded.Settings,"uBlock settings") { page.engine.popup(true) }
                        Glyph(Icons.Rounded.Close,"Close uBlock Origin") { a.dismissExtension() }
                    }
                    AndroidView(factory={extension.view},modifier=Modifier.fillMaxWidth().fillMaxHeight(.82f).navigationBarsPadding())
                }
            }
            val panel = a.panel
            if (panel != null && full == null) key(panel) {
                ModalBottomSheet(onDismissRequest={a.panel=null}, sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
                    containerColor=Surface1, contentColor=White, scrimColor=Color.Black.copy(.62f)) {
                    Box(Modifier.fillMaxWidth().padding(horizontal=20.dp).navigationBarsPadding().imePadding()
                        .padding(bottom=14.dp)) { PanelBody(a,panel) }
                }
            }
        }
    }
}

@Composable private fun ShieldButton(a:BrowserActivity,p:Page) {
    Box(Modifier.size(48.dp),contentAlignment=Alignment.Center) {
        Glyph(if(p.filtering) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
            "Site protection",if(p.filtering) accent else Silver) { a.panel=Panel.SHIELD }
        val badge=if(p.engine!=null)p.blockBadge else when {
            p.displayedHits>99 -> "99+"
            p.displayedHits>0 -> p.displayedHits.toString()
            else -> ""
        }
        if (p.filtering && badge.isNotBlank()) Text(
            badge,
            fontSize=10.sp, lineHeight=12.sp,fontWeight=FontWeight.Bold,color=Ink,
            modifier=Modifier.align(Alignment.BottomEnd).padding(bottom=3.dp,end=2.dp)
                .clip(CircleShape).background(accent).padding(horizontal=4.dp,vertical=1.dp))
    }
}

@Composable private fun NavBar(a: BrowserActivity,p: Page?,menu:()->Unit) {
    Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal=8.dp),horizontalArrangement=Arrangement.SpaceBetween,
        verticalAlignment=Alignment.CenterVertically) {
        if (p==null) Glyph(Icons.Rounded.Menu,"Menu",Silver,menu)
        else Glyph(Icons.AutoMirrored.Rounded.ArrowBack,"Back") {
            if (p.canBack()) p.back() else a.select(null)
        }
        if (p==null && !a.normal) Glyph(Icons.Rounded.VerifiedUser,"Shield",Silver) { a.panel=Panel.SHIELD }
        else if (p==null) Glyph(Icons.Rounded.Bookmarks,"Bookmarks",Silver) { a.panel=Panel.SAVED }
        else Glyph(Icons.Rounded.Refresh,"Reload") { p.reload() }
        Box(Modifier.size(46.dp).clip(CircleShape).background(accent.copy(.14f)),contentAlignment=Alignment.Center) {
            if (p==null) Glyph(Icons.Rounded.Home,"Home",accent) { a.select(null) }
            else if (a.canSave) Glyph(Icons.Rounded.FileDownload,"Find media",accent) { a.showMedia(p) }
            else Glyph(Icons.Rounded.Home,"Start page",accent) { a.select(null) }
        }
        IconButton(onClick={a.panel=Panel.TABS}) {
            Box(Modifier.size(23.dp).border(1.8.dp,White,RoundedCornerShape(6.dp)),contentAlignment=Alignment.Center) {
                Text(a.pages.size.toString(),color=White,fontSize=12.sp,fontWeight=FontWeight.Bold)
            }
        }
        if (!a.normal) Glyph(Icons.Rounded.Close,"End session") { a.finish() }
        else if (p==null) Glyph(Icons.Rounded.FolderOpen,"Downloads",Silver) { a.panel=Panel.DOWNLOADS }
        else Glyph(Icons.Rounded.Home,"Home") { a.select(null) }
    }
}

@Composable private fun Search(a: BrowserActivity,p: Page?) {
    var edit by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf(TextFieldValue()) }
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val isHome = p==null
    val placeholder = if (isHome) "Search Google or enter URL" else Uri.parse(p?.url).host.orEmpty()
    Row(Modifier.fillMaxWidth().height(if(isHome) 60.dp else 45.dp).clip(RoundedCornerShape(18.dp))
        .background(if (isHome) Surface2 else Surface1)
        .border(1.dp,if(edit) accent else Line, RoundedCornerShape(18.dp))
        .padding(start=14.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(if (isHome) Icons.Rounded.Search else Icons.Rounded.Lock,null,tint=if (isHome) accent else Silver,
            modifier=Modifier.size(if(isHome)24.dp else 15.dp))
        BasicTextField(value=value,onValueChange={value=it},singleLine=true,
            cursorBrush=SolidColor(accent),
            textStyle=TextStyle(color=White,fontSize=if (isHome) 16.sp else 14.sp),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Go,autoCorrectEnabled=false),
            keyboardActions=KeyboardActions(onGo={
                val s=value.text
                keyboard?.hide(); focus.clearFocus()
                a.go(s)
            }),modifier=Modifier.weight(1f).focusRequester(requester).onFocusChanged {
                edit=it.isFocused
                if(edit) {
                    val s=p?.url.orEmpty()
                    value=TextFieldValue(s,TextRange(0,s.length))
                } else value=TextFieldValue()
            }.padding(horizontal=10.dp,vertical=10.dp),decorationBox={ inner ->
                if (value.text.isEmpty()) Text(placeholder,maxLines=1,overflow=TextOverflow.Ellipsis,
                    fontSize=if(isHome) 15.sp else 14.sp,color=if(isHome) Silver else White)
                inner()
            })
        if (edit && value.text.isNotBlank()) Glyph(Icons.AutoMirrored.Rounded.ArrowForward,"Go",accent) {
            val s=value.text
            keyboard?.hide();focus.clearFocus()
            a.go(s)
        } else if (isHome || edit) Glyph(Icons.Rounded.ContentPaste,"Paste link",Silver) {
            val s = a.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount>0 }
                ?.getItemAt(0)?.text?.toString().orEmpty()
            if (s.isBlank()) a.say("Copy a link first") else {
                requester.requestFocus()
                val t=Policy.shared(s) ?: s.take(16384)
                value=TextFieldValue(t,TextRange(t.length))
            }
        }
    }
}
@Composable private fun ModeLabel(a: BrowserActivity) {
    Text(if (a.proxy) "PROXY TAB" else "PRIVATE TAB",color=accent,letterSpacing=1.3.sp,fontSize=11.sp,
        fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,
        modifier=Modifier.fillMaxWidth().background(accent.copy(.10f)).padding(5.dp))
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun StartPage(a: BrowserActivity) {
    val hue=accent
    val dialIcons=listOf(Icons.Rounded.PlayArrow,Icons.Rounded.CameraAlt,Icons.Rounded.Facebook,Icons.Rounded.Close,
        Icons.Rounded.PushPin,Icons.Rounded.Forum)
    val colors=listOf(Color(0xFFFF6371),Color(0xFFFF84B8),Color(0xFF74A6FF),White,Color(0xFFFF697F),Color(0xFFFF9769))
    Column(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(hue.copy(.11f),Ink),Offset(240f,120f),800f))
        .verticalScroll(rememberScrollState()).padding(horizontal=20.dp)) {
        Spacer(Modifier.height(15.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
            Row(Modifier.clip(CircleShape).background(hue.copy(.10f)).clickable { a.panel=Panel.SHIELD }
                .padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Rounded.VerifiedUser,null,tint=hue,modifier=Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (a.normal && !a.light) "uBlock Origin" else if (!a.shieldReady) "Basic shield" else if (a.normal) "Shield on" else if (a.proxy) "Proxy tab" else "Private tab",
                    color=hue,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
            }
            Glyph(Icons.Rounded.Tune,"Browser settings",Silver) { a.panel=Panel.PRIVACY }
        }
        Spacer(Modifier.height(36.dp))
        Row(verticalAlignment=Alignment.CenterVertically) {
            Brand(44)
            Spacer(Modifier.width(10.dp))
            Text("Secure",fontSize=39.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1.6).sp,color=White)
        }
        Spacer(Modifier.height(22.dp))
        Search(a,null)
        Spacer(Modifier.height(22.dp))
        Caption("Quick access")
        val cells=a.dials.size+if (a.normal) 1 else 0
        repeat((cells+3)/4) { row ->
            Row(Modifier.fillMaxWidth().padding(vertical=7.dp)) {
                repeat(4) { col ->
                    val i=row*4+col
                    val link=a.dials.getOrNull(i)
                    if (i>=cells) Spacer(Modifier.weight(1f))
                    else {
                        val original=listOf("YouTube","Instagram","Facebook","X","Pinterest","Reddit").indexOf(link?.title)
                        val tint=colors.getOrNull(original) ?: hue
                        Column(Modifier.weight(1f).clip(Round).combinedClickable(
                            onLongClick={ if (link!=null && a.normal) { a.dials.remove(link); a.persist("dials",a.dials); a.say("Shortcut removed") } },
                            onClick={ if(link==null) a.panel=Panel.SHORTCUT else a.go(link.url) }
                        ).padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Box(Modifier.size(53.dp).clip(RoundedCornerShape(17.dp)).background(Surface1)
                                .border(1.dp,Line, RoundedCornerShape(17.dp)),contentAlignment=Alignment.Center) {
                                if (link?.url==Policy.google) Text("G",color=Color(0xff74a9ff),fontSize=28.sp,fontWeight=FontWeight.Bold)
                                else if (original==0) Box(Modifier.size(31.dp,22.dp).clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFFFF3348)),contentAlignment=Alignment.Center) {
                                    Icon(Icons.Rounded.PlayArrow,null,modifier=Modifier.size(19.dp),tint=White)
                                } else Icon(if(link==null) Icons.Rounded.Add else dialIcons.getOrNull(original) ?: Icons.Rounded.Language,
                                    null,tint=tint,modifier=Modifier.size(27.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(link?.title ?: "Add",fontSize=12.sp,color=White,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (a.normal) {
            Caption("Tools")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                listOf(false,true).forEach { proxy ->
                    val h = if(proxy) Sky else Violet
                    Row(Modifier.weight(1f).clip(Round).background(h.copy(.09f)).clickable {
                        if(proxy) a.openProxy() else a.startActivity(Intent(a,PrivateActivity::class.java))
                    }.padding(horizontal=12.dp,vertical=17.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(if(proxy) Icons.Rounded.Public else Icons.Rounded.VisibilityOff,null,tint=h, modifier=Modifier.size(20.dp))
                        Spacer(Modifier.width(9.dp))
                        Text(if(proxy) "Proxy tab" else "Private tab",color=White,fontSize=14.sp,fontWeight=FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.clip(Round).background(Surface1).padding(horizontal=5.dp)) {
                Entry(Icons.Rounded.DataUsage,"Status saver","WhatsApp & Business") { a.panel=Panel.STATUS }
            }
        } else {
            Text(if (a.proxy) "Google Search, sites and media downloads use your configured proxy in this window."
            else "Separate session. Close with × to end it. Your network and the sites you visit can still see your activity.",
                color=Silver,fontSize=14.sp,lineHeight=21.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}
@Composable private fun SideMenu(a: BrowserActivity, close:()->Unit) {
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.padding(bottom=16.dp),verticalAlignment=Alignment.CenterVertically) {
            Brand(31)
            Text("Secure",Modifier.padding(start=8.dp).weight(1f),fontSize=26.sp,fontWeight=FontWeight.Bold)
            Glyph(Icons.Rounded.Close,"Close menu",Silver,close)
        }
        Entry(Icons.Rounded.Home,"Start page") { close(); a.select(null) }
        Entry(Icons.Rounded.Search,"Google Search") { close(); a.go(Policy.google,true) }
        Entry(Icons.Rounded.SmartDisplay,"YouTube") { close(); a.go(Policy.youtube,true) }
        if (a.proxy) Entry(Icons.Rounded.Public,"Google in normal tab","Leave proxy mode") { close();a.normalGoogle() }
        if (a.canSave) Entry(Icons.Rounded.FileDownload,"Downloads") { close(); a.panel=Panel.DOWNLOADS }
        Entry(Icons.Rounded.Tab,"Open tabs") { close(); a.panel=Panel.TABS }
        if (a.normal) {
            Entry(Icons.Rounded.DataUsage,"Status saver") { close(); a.panel=Panel.STATUS }
            Entry(Icons.Rounded.Bookmarks,"Bookmarks") { close(); a.panel=Panel.SAVED }
            Entry(Icons.Rounded.History,"History") { close(); a.panel=Panel.HISTORY }
            HorizontalDivider(color=Line)
            Entry(Icons.Rounded.VisibilityOff,"Private tab") { close(); a.startActivity(Intent(a,PrivateActivity::class.java)) }
            Entry(Icons.Rounded.Public,"Proxy tab") { close(); a.openProxy() }
        }
        a.current?.let { p ->
            if (a.normal) Entry(Icons.Rounded.BookmarkAdd,"Toggle bookmark") { close(); a.bookmark() }
            Entry(Icons.Rounded.DesktopWindows,if(p.desktop)"Mobile site" else "Desktop site") { close(); a.desktop(p) }
            if (a.normal) Entry(Icons.Rounded.Share,"Share link") {
                close()
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT,p.url),"Share link"))
            }
        }
        Entry(Icons.Rounded.VerifiedUser,"Site shield") { close(); a.panel=Panel.SHIELD }
        Entry(Icons.Rounded.Tune,"Privacy settings") { close(); a.panel=Panel.PRIVACY }
        if (!a.normal) Entry(Icons.Rounded.Close,"End session") { a.finish() }
        Text("Secure   /   8.2 preview",Modifier.padding(12.dp),color=Silver,fontSize=13.sp)
    }
}
@Composable private fun Failure(a: BrowserActivity,p: Page) {
    Column(Modifier.fillMaxSize().background(Ink).padding(24.dp),verticalArrangement=Arrangement.Center) {
        Icon(Icons.Rounded.CloudOff,null,tint=accent,modifier=Modifier.size(42.dp))
        Spacer(Modifier.height(18.dp))
        if(p.engineError) {
            Text("uBlock Origin could not start",fontSize=22.sp,fontWeight=FontWeight.Bold)
            Text("You can switch to WebView for new tabs. Its basic shield uses different rules.",color=Silver,modifier=Modifier.padding(vertical=14.dp))
            Action("Switch to WebView",Icons.Rounded.OpenInBrowser) {
                a.useLight(true)
                a.close(p)
                a.go(p.url,true)
            }
            return@Column
        }
        Text("Page unavailable",fontSize=25.sp,fontWeight=FontWeight.Bold)
        Text(if (a.proxy) "Check your proxy address and connection." else "Check the address and your connection.",
            color=Silver,modifier=Modifier.padding(vertical=14.dp))
        Action("Try again",Icons.Rounded.Refresh) { p.failure=false; p.reload() }
        if (a.normal) TextButton(onClick={a.openProxy(p.url)}) { Text("Open in proxy tab") }
        if (a.proxy) TextButton(onClick={a.normalGoogle()}) { Text("Open Google in a normal tab") }
    }
}


/** A fixed touch target remains available even when a lazy player has no file yet. */
@Composable private fun DownloadArrow(a:BrowserActivity,p:Page) {
    val count=p.media.count { it.savable }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val range=(constraints.maxHeight-with(LocalDensity.current){76.dp.roundToPx()}).coerceAtLeast(1)
        var fraction by remember { mutableFloatStateOf(.72f) }
        Box(Modifier.align(Alignment.TopEnd)
            .offset { IntOffset(0, 10.dp.roundToPx()+(fraction*range).roundToInt()) }
            .padding(end=11.dp)
            .size(50.dp)
            .pointerInput(range) {
                detectVerticalDragGestures { change, delta ->
                    change.consume()
                    fraction=(fraction+delta/range).coerceIn(0f,1f)
                }
            }
            .semantics { contentDescription=if(count>0)"Download media, $count available" else "Check for downloadable video" }
            .shadow(8.dp,CircleShape).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFFFF4855),Color(0xFFDB132E))))
            .border(1.dp,Color.White.copy(.55f),CircleShape)
            .clickable(role=Role.Button,onClick={a.showMedia(p)}),
            contentAlignment=Alignment.Center) {
            Icon(Icons.Rounded.FileDownload,null,tint=White,modifier=Modifier.size(28.dp))
            if (count>0) Box(Modifier.align(Alignment.TopEnd).padding(top=6.dp,end=6.dp)
                .size(10.dp).clip(CircleShape).background(Mint).border(1.dp,White,CircleShape))
        }
    }
}
