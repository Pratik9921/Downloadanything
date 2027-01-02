// Deterministic page fixtures. No network, accounts or live videos.
const vm=require('node:vm');
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const assets=path.join(__dirname,'../app/src/main/assets/secure-video');
const script=name=>fs.readFileSync(path.join(assets,name+'.js'),'utf8');
const id='abcDE012345', url='https://m.youtube.com/watch?v='+id;
const file='https://cdn.googlevideo.com/videoplayback?mime=video%2Fmp4';
const audio='https://cdn.googlevideo.com/videoplayback?mime=audio%2Fmp4';
const combined={url:file+'&itag=18',mimeType:'video/mp4; codecs="avc1, mp4a"',width:640,height:360};
const track={url:file,mimeType:'video/mp4; codecs="avc1"',width:1920,height:1080};
const sound={url:audio,mimeType:'audio/mp4; codecs="mp4a"',bitrate:128000};
const info={videoDetails:{videoId:id,title:'Test } { " '},playabilityStatus:{status:'OK'},
  streamingData:{formats:[combined],adaptiveFormats:[track,sound]}};
const el={currentSrc:'blob:test',paused:false,ended:false,readyState:4,getAttribute:()=>null,querySelectorAll:()=>[]};
let hits=0;
const button={textContent:'Download',getClientRects:()=>[1],getAttribute:()=>null,closest:()=>null,click:()=>++hits};
const hooks={}, doc={scripts:[],querySelector:()=>null,querySelectorAll:q=>
  q==='video,audio'?[el]:q.startsWith('ytm-')?[button]:[],addEventListener:(e,f)=>hooks[e]=f};
const event=[], env={URL,document:doc,performance:{getEntriesByType:()=>[],getEntriesByName:()=>[]},
 location:new URL(url),self:1,top:1,setTimeout:f=>f(),clearTimeout(){},addEventListener(){},
 __securePlayback:x=>event.push(x)};
vm.createContext(env);
vm.runInContext(script('inspect'),env);
function scan(v=info) {
  doc.scripts=[{textContent:'var ytInitialPlayerResponse = '+JSON.stringify(v)+';other();'}];
  return JSON.parse(JSON.stringify(env.__secureInspect()));
}
let result=scan();
assert.deepEqual(result[1].map(x=>x[5]),['pair','combined','audio']);
assert.equal(result[1][0][6],audio);
assert.equal(result[1][1][0],combined.url);
assert.equal(hits,0);
assert.equal(result[3],true);
assert.equal(env.__secureInspect(true),true);
assert.equal(hits,1);
for(const text of ['Download video','Download this video','डाउनलोड करें','डाउनलोड करा']){
  button.textContent=text;
  assert.equal(scan()[3],true);
}
button.textContent='Remove download';
assert.equal(scan()[3],false);
button.textContent='Download';
button.disabled=true;
assert.equal(scan()[3],false);
button.disabled=false;
button.closest=()=>({});
assert.equal(scan()[3],false);
button.closest=()=>null;
assert.equal(hits,1);
const blocked=[
 {...info,videoDetails:{videoId:'abcdeeeeeee'}},
 {...info,videoDetails:{videoId:id,isLive:true}},
 {...info,playabilityStatus:{status:'LOGIN_REQUIRED'}},
 {...info,streamingData:{formats:[{...combined,signatureCipher:'test'}]}},
 {...info,streamingData:{formats:[{...combined,drmFamilies:['protected']}]}},
 {...info,streamingData:{adaptiveFormats:[track]}}
];
for(const item of blocked)assert.deepEqual(scan(item)[1],[]);
vm.runInContext(script('playback'),env);
hooks.playing();
el.paused=true; hooks.pause();
assert.deepEqual(event,[true,false]);
env.location=new URL('https://media.example.org/watch');
el.currentSrc='https://media.example.org/clip.mp4';el.paused=false;
assert.equal(scan()[1][0][0],el.currentSrc);
assert.equal(scan()[1].length,1);
const webView='('+script('inspect').split(' = ').slice(1).join(' = ').trim().slice(0,-1)+')()';
assert.equal(vm.runInContext(webView,env)[1][0][0],el.currentSrc);
console.log('PASS · page scan, current video, file pairing, playback events and exclusions');

(async()=>{
  let reads=0;
  env.AbortController=AbortController;
  env.TextDecoder=TextDecoder;
  env.location=new URL(url);
  el.currentSrc='blob:test';
  doc.scripts=[{textContent:'var ytInitialPlayerResponse = '+JSON.stringify(blocked[0])}];
  env.fetch=async(target,opts)=>{
    assert.equal(target,url);
    assert.equal(opts.credentials,'omit');
    assert.equal(opts.redirect,'error');
    reads++;
    return new Response('<script>window["ytInitialPlayerResponse"] = '+JSON.stringify(info)+';</script>',
      {headers:{'Content-Type':'text/html'}});
  };
  assert.equal(env.__secureInspect()[1].length,0);
  assert.equal(reads,0);
  const fresh=await env.__secureInspect(false,true);
  assert.equal(fresh[1][0][6],audio);
  assert.equal(reads,1);
  doc.scripts=[{textContent:'var ytInitialPlayerResponse = '+JSON.stringify(blocked[2])}];
  assert.equal((await env.__secureInspect(false,true))[1].length,0);
  assert.equal(reads,1);
  env.location=new URL('https://m.youtube.com.example.org/watch?v='+id);
  await env.__secureInspect(false,true);
  assert.equal(reads,1);
  console.log('PASS · one public document request for a navigation with stale metadata');
  env.location=new URL(url);
  doc.scripts=[];
  env.setTimeout=()=>0;
  env.fetch=async()=>new Response('unavailable',{status:503});
  const fallback='https://fixture.test/export';
  el.querySelectorAll=()=>[{src:fallback,type:'video/mp4'}];
  let failed=await env.__secureInspect(false,true);
  assert.equal(failed[1][0][0],fallback);
  assert.equal(failed[4],'network');
  el.querySelectorAll=()=>[];
  const orig=doc.querySelectorAll;
  doc.querySelectorAll=q=>q==='a[download]'?[{href:fallback,download:'clip.MP4'}]:orig(q);
  failed=await env.__secureInspect(false,true);
  assert.equal(failed[1][0][1],'video/mp4');
  doc.querySelectorAll=orig;
  env.fetch=async()=>new Response('no data',{headers:{'Content-Type':'text/html'}});
  assert.equal((await env.__secureInspect(false,true))[4],'incomplete');
  env.setTimeout=f=>f();
  env.fetch=async()=>{throw Error('cancelled')};
  assert.equal((await env.__secureInspect(false,true))[4],'timeout');
  assert.equal(scan(blocked[2])[4],'unavailable');
  console.log('PASS · official controls, late sources, extensionless files and errors');
  env.window={scrollY:72,scrollTo:(_,y)=>env.window.scrollY=y};
  Object.assign(el,{paused:false,muted:false,volume:1,currentTime:27.4,duration:100,
    pause(){this.paused=true}});
  vm.runInContext(script('tab'),env);
  assert.deepEqual(Array.from(env.__secureTab()),[27,72,true]);
  env.__secureTab('pause');
  el.currentTime=0;
  env.__secureTab('restore',27,72);
  assert.equal(el.currentTime,27);
  assert.equal(el.paused,true);
  el.currentTime=0;
  el.duration=Infinity;
  env.__secureTab('restore',72,0);
  assert.equal(el.currentTime,0);
  const sent=[];
  doc.scripts=[];
  let receive;
  env.browser={runtime:{connectNative:()=>({onMessage:{addListener:f=>receive=f},
    onDisconnect:{addListener:()=>{}},postMessage:x=>sent.push(x)})}};
  vm.runInContext(script('session'),env);
  env.fetch=async()=>{env.location.hash='t=11';return new Response('',{status:404})};
  receive({scan:true,scanId:17});
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(sent[0].scanId,17);
  assert.equal(sent[0].url,url);
  assert.equal(sent[0].sources[4],'network');
  receive({checkpoint:true});
  assert.equal(sent.at(-1).checkpoint[1],72);
  console.log('PASS · resume position, no autoplay, live stream exclusion and tab messages');
})().catch(e=>{console.error(e);process.exitCode=1});
