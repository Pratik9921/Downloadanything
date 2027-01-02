globalThis.__secureInspect = (()=>{
      const result=[],seen=new Set();
      let player=false;
      const add=(u,t='',w=0,h=0,playing=false)=>{
        if(!u||typeof u!=='string'||u.length>16384||!u.startsWith('https://')||seen.has(u)||result.length>=32)return;
        seen.add(u); result.push([u,String(t||'').slice(0,100),w,h,playing]);
      };
      for(const el of Array.from(document.querySelectorAll('video,audio')).slice(0,10)){
        player=true;
        const active=!el.paused&&!el.ended;
        const type=el.getAttribute('type')||'';
        add(el.currentSrc||el.src,type,el.videoWidth,el.videoHeight,active);
        for(const source of Array.from(el.querySelectorAll('source')).slice(0,8)){
          add(source.src,source.type,source.width||0,source.height||0);
        }
      }
      for(const el of Array.from(document.querySelectorAll('meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[property="og:audio"],link[as="video"],a[download]')).slice(0,12)){
        add(el.content||el.href,el.type);
      }
      if(!location.hostname.endsWith('youtube.com')){
        for(const item of performance.getEntriesByType('resource').slice(-80).reverse()){
          if(/\.(mp4|m4a|m3u8|mpd|webm|ogg|mov|mp3)(?:[?#]|$)/i.test(item.name)) add(item.name);
        }
      }
      return [player,result];
    });
