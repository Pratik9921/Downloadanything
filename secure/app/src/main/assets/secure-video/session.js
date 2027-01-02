// Inspect only the top-level document. This script never changes the site's player or CSS.
(() => {
  if (self !== top) return;
  let port = null, timer = null;
  const youtube = /(^|\.)youtube\.com$/.test(location.hostname);
  function inspect() {
    clearTimeout(timer);
    if (!port) return;
    const [player,items]=globalThis.__secureInspect();
    const files=[];
    let length=0;
    for(const item of items){
      length+=item[0].length;
      if(length>65536)break;
      files.push(item);
    }
    port.postMessage({url:location.href, sources:[player,files]});
  }
  function connect() {
    if(port)return;
    const channel=browser.runtime.connectNative('secureVideo');
    port=channel;
    channel.onMessage.addListener(m=>{if(m.scan)inspect()});
    channel.onDisconnect.addListener(()=>{if(channel===port)port=null});
  }
  function later(){
    clearTimeout(timer);
    if(!youtube)timer=setTimeout(inspect,180);
  }
  addEventListener('pageshow',()=>{connect();later()});
  addEventListener('pagehide',()=>{clearTimeout(timer);if(port)port.disconnect();port=null});
  document.addEventListener('loadedmetadata',later,true);
  document.addEventListener('playing',later,true);
  connect();
})()
