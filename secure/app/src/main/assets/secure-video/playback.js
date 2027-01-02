// Only a playback state change goes to the toolbar, never a periodic player poll.
(() => {
  if(self!==top || !/^(?:www\.|m\.|music\.)?youtube\.com$/.test(location.hostname) ||
     globalThis.__securePlaybackListening)return;
  globalThis.__securePlaybackListening=true;
  let timer, last='';
  function update(){
    const playing=Array.from(document.querySelectorAll('video,audio')).some(m=>!m.paused&&!m.ended&&m.readyState>=2);
    const key=location.href+' '+playing;
    if(key===last)return;
    last=key;
    if(typeof globalThis.__securePlayback==='function')globalThis.__securePlayback(playing);
    else globalThis.SecurePlayback?.postMessage(JSON.stringify({url:location.href,playing}));
  }
  function sync(){clearTimeout(timer);timer=setTimeout(update,95);}
  for(const event of ['playing','pause','ended','emptied','yt-navigate-finish'])
    document.addEventListener(event,sync,true);
  addEventListener('pageshow',()=>{last='';sync()});
  addEventListener('pagehide',()=>clearTimeout(timer));
  sync();
})();
