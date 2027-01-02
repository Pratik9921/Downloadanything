// Inspect only the top-level document. Never change site layout or playback controls.
(() => {
  if(self!==top)return;
  let port=null, timer=null;
  const youtube=/(^|\.)youtube\.com$/.test(location.hostname);
  function send(data){
    if(!port)connect();
    try {port.postMessage({url:location.href,...data});} catch {port=null;}
  }
  async function inspect(scanId){
    clearTimeout(timer);
    const at=location.href, channel=port;
    const [player,items,id,site]=await globalThis.__secureInspect(false,!!scanId);
    if(channel!==port || at!==location.href)return;
    const files=[];
    let length=0;
    for(const item of items){
      length+=item[0].length+(item[6]||'').length;
      if(length>180000)break;
      files.push(item);
    }
    send({sources:[player,files,id,site],scanId});
  }
  function connect(){
    if(port)return;
    const channel=browser.runtime.connectNative('secureVideo');
    port=channel;
    channel.onMessage.addListener(m=>{
      if(m.scan)inspect(m.scanId);
      else if(m.downloadAt && m.downloadAt===location.href)send({opened:globalThis.__secureInspect(true)});
    });
    channel.onDisconnect.addListener(()=>{if(channel===port)port=null});
  }
  function later(){
    clearTimeout(timer);
    if(!youtube)timer=setTimeout(()=>inspect(0),180);
  }
  if(youtube)globalThis.__securePlayback=playing=>send({playing});
  addEventListener('pageshow',()=>{connect();later()});
  addEventListener('pagehide',()=>{clearTimeout(timer);if(port)port.disconnect();port=null});
  document.addEventListener('loadedmetadata',later,true);
  document.addEventListener('playing',later,true);
  connect();
})()
