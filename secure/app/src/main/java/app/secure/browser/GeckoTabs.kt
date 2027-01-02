package app.secure.browser

import android.content.Context
import android.util.Log
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.mozilla.geckoview.*
import java.lang.ref.WeakReference

/** Normal Gecko tabs share an extension installation. Private and proxy windows use separate WebViews. */
object GeckoEngine {
    data class Installed(val blocker:WebExtension, val controls:WebExtension)
    private var startup:CompletableDeferred<Installed>?=null
    private var owner=WeakReference<BrowserActivity>(null)
    lateinit var runtime:GeckoRuntime
        private set
    var defaultAction:WebExtension.Action?=null
        private set
    fun focus(a:BrowserActivity) { owner=WeakReference(a) }
    fun clear(context:Context) {
        if (!::runtime.isInitialized && !context.getSharedPreferences("browser_NORMAL",0).getBoolean("geckoUsed",false)) return
        start(context)
        if (::runtime.isInitialized) runtime.storageController.clearData(StorageController.ClearFlags.SITE_DATA)
    }
    fun start(context:Context):CompletableDeferred<Installed> {
        startup?.let { return it }
        val ready=CompletableDeferred<Installed>()
        startup=ready
        fun fail(reason:Throwable?) {
            Log.w("Secure","Extension unavailable: "+reason?.javaClass?.simpleName)
            ready.completeExceptionally(reason ?: IllegalStateException("Extension unavailable"))
        }
        try {
            val settings = GeckoRuntimeSettings.Builder()
                .allowInsecureConnections(GeckoRuntimeSettings.HTTPS_ONLY)
                .contentBlocking(ContentBlocking.Settings.Builder()
                    .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY).build())
                .remoteDebuggingEnabled(false).build()
            runtime=GeckoRuntime.create(context.applicationContext,settings)
            runtime.warmUp()
            context.getSharedPreferences("browser_NORMAL",0).edit().putBoolean("geckoUsed",true).apply()
            val controller=runtime.webExtensionController
            controller.ensureBuiltIn("resource://android/assets/ublock/","uBlock0@raymondhill.net").accept({ blocker ->
                if(blocker==null || !blocker.metaData.enabled) fail(null)
                else {
                    blocker.setActionDelegate(object:WebExtension.ActionDelegate {
                        override fun onBrowserAction(extension:WebExtension,session:GeckoSession?,action:WebExtension.Action) {
                            if(session==null)defaultAction=action
                        }
                        override fun onTogglePopup(extension:WebExtension,action:WebExtension.Action):GeckoResult<GeckoSession>? {
                            val activity=owner.get() ?: return null
                            val tab=activity.current?.engine ?: return null
                            if(activity.isFinishing || activity.isDestroyed)return null
                            return GeckoResult.fromValue(tab.popup(false))
                        }
                    })
                    controller.ensureBuiltIn("resource://android/assets/secure-video/","video@secure.browser").accept({ controls ->
                        if(controls==null || !controls.metaData.enabled) fail(null)
                        else {
                            Log.i("Secure","uBlock Origin and media controls ready")
                            ready.complete(Installed(blocker,controls))
                        }
                    },::fail)
                }
            },::fail)
        } catch(error:Exception) { fail(error) }
          catch(error:LinkageError) { fail(error) }
        return ready
    }
}

class ExtensionPanel(a:BrowserActivity,val session:GeckoSession=GeckoSession()) {
    val view=GeckoView(a)
    fun close() {
        view.releaseSession()
        if(session.isOpen)session.close()
    }
}

class GeckoTab(private val a:BrowserActivity) {
    val widget=GeckoView(a)
    // A backgrounded activity and a deliberately deselected tab are different.
    // BrowserActivity pauses the latter explicitly. Sites still see normal visibility events.
    private val session=GeckoSession(GeckoSessionSettings.Builder().suspendMediaWhenInactive(false).build())
    private var player:MediaSession?=null
    private val mediaEvents=object:MediaSession.Delegate {
        override fun onPlay(session:GeckoSession,mediaSession:MediaSession) {
            if(destroyed)return
            player=mediaSession
            a.audioChanged(page,true)
        }
        override fun onPause(session:GeckoSession,mediaSession:MediaSession)=ended(mediaSession)
        override fun onStop(session:GeckoSession,mediaSession:MediaSession)=ended(mediaSession)
        override fun onDeactivated(session:GeckoSession,mediaSession:MediaSession)=ended(mediaSession)
        private fun ended(mediaSession:MediaSession) {
            if(destroyed || player!==mediaSession)return
            player=null
            a.audioChanged(page,false)
        }
    }
    fun pauseMedia(){
        if(!initialized || destroyed)return
        runCatching { player?.pause() }
        runCatching { link?.postMessage(JSONObject().put("pauseAt",page.url)) }
    }
    fun checkpoint() {
        runCatching { link?.postMessage(JSONObject().put("checkpoint",true)) }
    }
    private fun restorePoint() {
        val point=page.resumePoint ?: return
        val channel=link ?: return
        if(point.url==page.url && page.progress==100)runCatching {
            channel.postMessage(JSONObject().put("restoreAt",point.url).put("seconds",point.seconds).put("scroll",point.scroll))
            page.resumePoint=null
        }
    }
    private lateinit var page:Page
    private var destroyed=false
    private var active=false
    private var pending=""
    private var initialized=false
    private var link:WebExtension.Port?=null
    private var browserAction:WebExtension.Action?=null
    private var blocker:WebExtension?=null
    var back=false
        private set
    var ua=GeckoSession.getDefaultUserAgent()
        private set

    fun initialize(p:Page) {
        page=p
        a.lifecycleScope.launch {
            try {
                val pair=withTimeout(60000){GeckoEngine.start(a).await()}
                if(destroyed)return@launch
                blocker=pair.blocker
                navigation()
                session.mediaSessionDelegate=mediaEvents
                session.open(GeckoEngine.runtime)
                session.webExtensionController.setMessageDelegate(pair.controls,messages,"secureVideo")
                session.webExtensionController.setActionDelegate(pair.blocker,actions)
                widget.setSession(session)
                initialized=true
                page.engineReady=true
                activate(active)
                if(pending.isNotBlank())session.loadUri(pending)
            } catch(error:Exception) {
                if (!destroyed) {
                    Log.w("Secure","Gecko or extension startup failed: "+error.javaClass.simpleName)
                    page.engineError=true
                    page.failure=true
                }
            }
        }
    }
    fun load(url:String) {
        pending=url
        if(initialized)session.loadUri(url)
    }
    fun activate(on:Boolean) {
        active=on
        if (!initialized || !session.isOpen) return
        if(on)GeckoEngine.focus(a)
        session.setActive(on)
        GeckoEngine.runtime.webExtensionController.setTabActive(session,on)
    }
    fun reload(){ if(initialized && session.isOpen)session.reload() }
    fun goBack(){if(back)session.goBack()}
    fun exitFull(){ if(session.isOpen)session.exitFullScreen() }
    fun desktop(on:Boolean) {
        session.settings.userAgentMode=if(on)GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        session.settings.viewportMode=if(on)GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        if(initialized)session.userAgent.accept{if(it!=null)ua=it}
        reload()
    }
    fun siteDownload(url:String){
        if(link==null)return a.say("The tab is still loading")
        runCatching { link?.postMessage(JSONObject().put("downloadAt",url)) }
            .onFailure { a.say("Check the page again") }
    }
    fun scan(id:Int=page.scanId){
        runCatching { link?.postMessage(JSONObject().put("scan",true).put("scanId",id)) }
    }
    fun destroy() {
        destroyed=true
        player=null
        session.mediaSessionDelegate=null
        link?.disconnect()
        link=null
        widget.releaseSession()
        if(session.isOpen)session.close()
    }
    fun openControls() {
        val action=browserAction ?: GeckoEngine.defaultAction
        if(action!=null)action.click() else popup(true)
    }
    fun popup(settings:Boolean):GeckoSession {
        a.dismissExtension()
        val surface=ExtensionPanel(a)
        val child=surface.session
        val root=blocker!!.metaData.baseUrl
        child.navigationDelegate=object:GeckoSession.NavigationDelegate {
            override fun onLoadRequest(session:GeckoSession,request:GeckoSession.NavigationDelegate.LoadRequest):GeckoResult<AllowOrDeny> {
                return if (request.uri.startsWith(root)) GeckoResult.allow() else GeckoResult.deny()
            }
        }
        child.contentDelegate=object:GeckoSession.ContentDelegate {
            override fun onCloseRequest(session:GeckoSession) { if(a.extension===surface)a.dismissExtension() }
        }
        child.open(GeckoEngine.runtime)
        surface.view.setSession(child)
        a.panel=null
        a.extension=surface
        if(settings)child.loadUri(blocker!!.metaData.optionsPageUrl ?: root+"dashboard.html")
        return child
    }
    private val actions=object:WebExtension.ActionDelegate {
        override fun onBrowserAction(extension:WebExtension,session:GeckoSession?,action:WebExtension.Action) {
            if(destroyed || (session!=null && session!==this@GeckoTab.session))return
            browserAction=action
            action.badgeText?.let{page.blockBadge=it.take(6)}
        }
    }
    private val messages=object:WebExtension.MessageDelegate, WebExtension.PortDelegate {
        override fun onConnect(port:WebExtension.Port) {
            if(destroyed || port.sender.session!==session || !port.sender.isTopLevel ||
                Policy.https(port.sender.url)==null) { port.disconnect();return }
            link=port
            port.setDelegate(this)
            restorePoint()
            if(page.scanning)scan()
        }
        override fun onDisconnect(port:WebExtension.Port) { if(link===port)link=null }
        override fun onPortMessage(message:Any,port:WebExtension.Port) {
            if(destroyed || link!==port || message !is JSONObject)return
            val url=Policy.https(message.optString("url")) ?: return
            if(message.has("playing")){
                page.playback(url,message.optBoolean("playing"))
                return
            }
            if(message.has("opened")){
                if(!message.optBoolean("opened"))a.say("Reopen the video to check available downloads")
                return
            }
            val sameItem=Policy.videoId(url)?.let{it==Policy.videoId(page.origin)}==true
            if(!sameItem && url.substringBefore('#')!=page.origin.substringBefore('#'))return
            message.optJSONArray("checkpoint")?.let {
                page.checkpoint(it)
                return
            }
            val scanId=message.optInt("scanId")
            if(scanId!=0 && scanId!=page.scanId)return
            val entries=message.optJSONArray("sources") ?: return
            val result=runCatching { Discovery.decode(entries.toString(),page.origin) }.getOrNull() ?: return
            page.acceptSources(result,scanId!=0)
        }
    }
    private fun navigation() {
        session.navigationDelegate=object:GeckoSession.NavigationDelegate {
            override fun onLoadRequest(session:GeckoSession,request:GeckoSession.NavigationDelegate.LoadRequest):GeckoResult<AllowOrDeny> {
                if(request.uri=="about:blank")return GeckoResult.allow()
                if(Policy.https(request.uri)==null) return GeckoResult.deny()
                if(request.target==GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                    if(request.hasUserGesture && active)widget.post { if(!destroyed && active)a.go(request.uri,true) }
                    return GeckoResult.deny()
                }
                return GeckoResult.allow()
            }
            override fun onLocationChange(session:GeckoSession,url:String?,perms:List<GeckoSession.PermissionDelegate.ContentPermission>,hasUserGesture:Boolean) {
                if (url!=null && !destroyed && Policy.https(url)!=null)a.location(page,url)
            }
            override fun onCanGoBack(session:GeckoSession,canGoBack:Boolean){back=canGoBack}
            override fun onLoadError(session:GeckoSession,uri:String?,error:WebRequestError):GeckoResult<String>? {
                if(!destroyed && uri!=null && Policy.https(uri)!=null) {
                    page.failure=true
                    page.progress=100
                }
                return null
            }
        }
        session.progressDelegate=object:GeckoSession.ProgressDelegate {
            override fun onPageStart(session:GeckoSession,url:String) {
                if(Policy.https(url)==null || destroyed)return
                a.begin(page,url)
                page.blockBadge=""
                page.progress=5
            }
            override fun onProgressChange(session:GeckoSession,progress:Int) {if(progress-page.progress>=5)page.progress=progress}
            override fun onPageStop(session:GeckoSession,success:Boolean) {
                page.progress=100
                if(!destroyed && success){
                    a.recordHistory(page,page.url)
                    restorePoint()
                }
            }
        }
        session.contentDelegate=object:GeckoSession.ContentDelegate {
            override fun onTitleChange(session:GeckoSession,title:String?) {page.title=title.orEmpty().take(140)}
            override fun onFullScreen(session:GeckoSession,fullScreen:Boolean){
                if(!destroyed && a.current===page)a.changeFull(page,fullScreen)
            }
            override fun onExternalResponse(session:GeckoSession,response:WebResponse) {
                runCatching { response.body?.close() }
                if(destroyed || a.current!==page)return
                val item=Policy.media(response.uri,response.headers["Content-Type"].orEmpty())
                if(item!=null){page.add(item);a.panel=Panel.MEDIA}
                else a.say("No supported media file")
            }
            override fun onCrash(session:GeckoSession){ if(!destroyed)a.close(page) }
            override fun onKill(session:GeckoSession){ if(!destroyed)a.close(page) }
        }
    }
}
