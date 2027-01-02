globalThis.__secureInspect = ((openSiteDownload=false,checkCurrent=false)=>{
  const result=[], seen=new Set();
  const youtube=/^(?:www\.|m\.|music\.)?youtube\.com$/.test(location.hostname);
  const videoId=()=>youtube ? (location.pathname==='/watch' ? new URL(location.href).searchParams.get('v')
    : location.pathname.match(/^\/(?:shorts|embed)\/([\w-]+)/)?.[1]) : '';
  const id=videoId()||'';
  let player=!!document.querySelector('video,audio');
  // Only surface YouTube's own visible offline action for the active watch page.
  // Never click a menu item, a recommendation or a "Remove download" control.
  function offlineButton(){
    if(!/^[\w-]{11}$/.test(id) || videoId()!==id)return;
    const allowed=/^(?:download(?: (?:this )?video)?|डाउनलोड(?: करें| करा)?|वीडियो डाउनलोड करें|व्हिडिओ डाउनलोड करा)$/i;
    const controls=document.querySelectorAll(
      'ytm-download-button-renderer button, ytd-download-button-renderer button, button[aria-label], [role="button"][aria-label], ytm-slim-video-action-bar-renderer button, #actions button'
    );
    for(const b of controls){
      if(b.disabled || b.getAttribute('aria-disabled')==='true' || b.getAttribute('aria-pressed')==='true')continue;
      const label=(b.getAttribute('aria-label')||b.textContent||'').trim().replace(/\s+/g,' ');
      if(!allowed.test(label) || b.closest('ytm-compact-video-renderer,ytm-rich-item-renderer,ytd-compact-video-renderer,ytm-video-with-context-renderer,ytm-playlist-panel-video-renderer,ytd-rich-item-renderer,[role="dialog"],[role="menu"],[hidden],[aria-hidden="true"]'))continue;
      if(b.getClientRects().length && (!b.checkVisibility || b.checkVisibility({visibilityProperty:true,opacityProperty:true})))return b;
    }
  }
  if(openSiteDownload){
    const siteAction=offlineButton();
    if(siteAction)siteAction.click();
    return !!siteAction;
  }
  const add=(u,t='',w=0,h=0,playing=false,kind='',audio='')=>{
    if(!u||typeof u!=='string'||u.length>16384||!u.startsWith('https://')||seen.has(u)||result.length>=32)return;
    seen.add(u); result.push([u,String(t||'').slice(0,100),w,h,playing,kind,audio]);
  };
  let issue='';
  // Only use complete URLs offered by the site's public document for the selected video.
  // No private player APIs, URL rewriting or DRM handling.
  if(id && /^[\w-]{11}$/.test(id)){
    let matched=false;
    function parseFiles(scripts) {
      let budget=6000000;
      for(const script of scripts){
        if(script.src)continue;
        const raw=script.textContent||'';
        budget-=raw.length;
        if(budget<0)break;
        const match=/(?:\bytInitialPlayerResponse|window\[['"]ytInitialPlayerResponse['"]\])\s*=\s*(\{)/.exec(raw);
        if(!match)continue;
        const start=match.index+match[0].length-1;
        let depth=0,str=false,info=null;
        for(let i=start;i<raw.length;i++){
          const c=raw[i];
          if(str && c==='\\'){i++;continue;}
          if(c==='"'){str=!str;continue;}
          if(str)continue;
          if(c==='{')depth++;
          if(c==='}'&&--depth===0){
            try{info=JSON.parse(raw.slice(start,i+1));}catch{}
            break;
          }
        }
        if(info?.videoDetails?.videoId!==id)continue;
        matched=true;
        const data=info.streamingData;
        if(!data || info.playabilityStatus?.status!=='OK' || info.videoDetails.isLive ||
           info.videoDetails.isPrivate || data.licenseInfos?.length){issue='unavailable';break;}
        const plain=f=>typeof f?.url==='string' && f.url.length<=16384 &&
          f.url.startsWith('https://') && !f.cipher && !f.signatureCipher && !f.drmFamilies?.length &&
          !f.drmTrackType && !f.isDrc && !f.isExternal;
        const tracks=Array.isArray(data.adaptiveFormats)?data.adaptiveFormats.slice(0,96).filter(plain):[];
        const sound=tracks.filter(f=>/^audio\/mp4.*mp4a/i.test(f.mimeType) &&
          (!f.audioTrack || f.audioTrack.audioIsDefault)).sort((a,b)=>b.bitrate-a.bitrate)[0];
        const options=[];
        for(const f of (Array.isArray(data.formats)?data.formats:[]).slice(0,32).filter(plain)){
          if(/^video\/(mp4|webm)/i.test(f.mimeType) && (f.audioQuality || f.audioChannels || /mp4a|opus|vorbis/i.test(f.mimeType)))
            options.push({f,kind:'combined',audio:''});
        }
        if(sound){
          for(const f of tracks.filter(f=>/^video\/mp4.*avc1/i.test(f.mimeType)))
            options.push({f,kind:'pair',audio:sound.url});
        }
        options.sort((a,b)=>b.f.height-a.f.height || (a.kind==='combined'?0:1)-(b.kind==='combined'?0:1));
        for(const {f,kind,audio} of options.slice(0,14)) add(f.url,f.mimeType,f.width,f.height,false,kind,audio);
        if(sound)add(sound.url,sound.mimeType,0,0,false,'audio');
        break;
      }
    }
    parseFiles(Array.from(document.scripts).slice(0,160));
    // A client-side navigation can leave only the previous video's metadata in the DOM.
    // On a user's download tap, read just the matching public watch page, without a login.
    if(checkCurrent && !matched && location.protocol==='https:' && !location.port &&
       !Array.from(document.querySelectorAll('video')).some(v=>v.currentSrc?.startsWith('https://') || v.mediaKeys)) {
      return (async()=>{
        const cancel=new AbortController();
        const timer=setTimeout(()=>cancel.abort(),5500);
        let reader;
        try {
          const target=location.origin+'/watch?v='+id;
          const response=await fetch(target,{credentials:'omit',redirect:'error',
            referrerPolicy:'no-referrer',signal:cancel.signal,headers:{Accept:'text/html'}});
          if(response.ok && response.headers.get('content-type')?.includes('text/html') && response.body){
            reader=response.body.getReader();
            let text='', size=0, lastScan=-262144;
            const decoder=new TextDecoder();
            while(size<6000000){
              const chunk=await reader.read();
              if(chunk.done)break;
              size+=chunk.value.length;
              if(size>6000000)break;
              text+=decoder.decode(chunk.value,{stream:true});
              if(size-lastScan>=262144 && text.includes('ytInitialPlayerResponse') && text.includes('</script>')){
                lastScan=size;
                parseFiles([{textContent:text}]);
                if(matched)break;
              }
            }
            if(!matched)parseFiles([{textContent:text}]);
            if(!matched)issue='incomplete';
          } else issue=response.ok?'incomplete':'network';
        } catch {
          issue=cancel.signal.aborted?'timeout':'network';
        } finally {
          clearTimeout(timer);
          if(reader)reader.cancel().catch(()=>{});
          cancel.abort();
        }
        if(videoId()!==id)return [false,[],id,false,'incomplete'];
        return readPage();
      })();
    }
  }
  return readPage();
  function readPage(){
    for(const el of Array.from(document.querySelectorAll('video,audio')).slice(0,10)){
      player=true;
      if(el.mediaKeys)continue;
      const active=!el.paused&&!el.ended, src=el.currentSrc||el.src;
      const sources=Array.from(el.querySelectorAll('source')).slice(0,8);
      const type=el.getAttribute('type')||sources.find(s=>s.src===src)?.type||
        (src && performance.getEntriesByName(src,'resource').slice(-1)[0]?.contentType)||'';
      if(youtube && id && src && src.startsWith('https://')){
        const u=new URL(src);
        if(['18','22'].includes(u.searchParams.get('itag')) && active)
          add(src,'video/mp4',el.videoWidth,el.videoHeight,true,'combined');
      }
      add(src,type,el.videoWidth,el.videoHeight,active);
      for(const s of sources)add(s.src,s.type,s.width||0,s.height||0);
    }
    const ogType=document.querySelector('meta[property="og:video:type"]')?.content;
    for(const el of Array.from(document.querySelectorAll('meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[property="og:audio"],link[as="video"]')).slice(0,18)){
      const hint=el.type || (el.getAttribute('property')?.startsWith('og:video')?ogType:'');
      add(el.content||el.href,hint);
    }
    // Check the document even if a later metadata request fails. Some file endpoints
    // only declare the extension in the download attribute, not in their path.
    const fileTypes={mp4:'video/mp4',webm:'video/webm',mov:'video/quicktime',m4a:'audio/mp4',
      mp3:'audio/mpeg',ogg:'audio/ogg',m3u8:'application/vnd.apple.mpegurl'};
    for(const link of Array.from(document.querySelectorAll('a[download]')).slice(0,24)){
      const ext=link.download?.match(/\.([a-z0-9]+)$/i)?.[1]?.toLowerCase();
      const hint=link.type && link.type!=='application/octet-stream' ? link.type : fileTypes[ext];
      add(link.href,hint);
    }
    if(!youtube){
      for(const item of performance.getEntriesByType('resource').slice(-120).reverse()){
        const mime=item.contentType||'';
        if(/\.(mp4|m4a|m3u8|mpd|webm|ogg|mov|mp3)(?:[?#]|$)/i.test(item.name) ||
          (/^(audio|video)\//.test(mime) && /^(audio|video)$/.test(item.initiatorType)) ||
          /mpegurl|dash\+xml/i.test(mime))add(item.name,mime);
      }
      for(const a of Array.from(document.querySelectorAll('a[href]')).slice(0,180))
        if(/\.(mp4|m4a|m3u8|webm|ogg|mov|mp3)(?:[?#]|$)/i.test(a.href))add(a.href,a.type);
    }
    return [player,result,id,!!offlineButton(),issue];
  }
});
