// Top-level HTML only. No playback is started, and page visibility is never overridden.
globalThis.__secureTab = ((action='state',seconds=0,y=0)=>{
  const elements=Array.from(document.querySelectorAll('video,audio')).slice(0,16);
  if(action==='pause'){
    for(const m of elements)if(!m.paused && !m.ended)m.pause();
    return;
  }
  const playing=m=>!m.paused && !m.ended;
  const current=elements.find(m=>playing(m) && !m.muted && m.volume>0) ||
    elements.find(playing) || elements.find(m=>m.currentTime>0) || elements[0];
  if(action==='restore'){
    if(y>0)window.scrollTo(0,y);
    if(!(seconds>0))return;
    // Never seek an ambiguous set of previews, a live stream or a new page.
    const at=location.href;
    const seek=()=>{
      if(location.href!==at)return;
      const media=document.querySelectorAll('video,audio');
      if(media.length!==1)return;
      const m=media[0];
      if(!Number.isFinite(m.duration) || m.duration<=seconds || m.currentTime>3)return;
      try {m.currentTime=seconds;}catch{}
    };
    if(current?.readyState>=1)seek();
    else document.addEventListener('loadedmetadata',seek,{once:true,capture:true});
    return;
  }
  const secondsNow=Number.isFinite(current?.duration)?Math.floor(current.currentTime):0;
  return [Math.max(0,secondsNow),Math.max(0,Math.floor(window.scrollY)),
    !!current && playing(current) && !current.muted && current.volume>0];
});
