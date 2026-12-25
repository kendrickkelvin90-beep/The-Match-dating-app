(() => {
  "use strict";
  const ago = value => {
    const ms = Date.now() - new Date(value).getTime();
    if (!Number.isFinite(ms) || ms < 0) return "now";
    if (ms < 60000) return "now";
    if (ms < 3600000) return Math.floor(ms/60000)+"m";
    if (ms < 86400000) return Math.floor(ms/3600000)+"h";
    return Math.floor(ms/86400000)+"d";
  };
  const enhanceMedia = media => {
    if (!media || media.dataset.storyMediaEnhanced==="1") return;
    media.dataset.storyMediaEnhanced="1";
    const applyFit=()=>{
      const w=media.videoWidth||media.naturalWidth||0, h=media.videoHeight||media.naturalHeight||0;
      if(!w||!h)return;
      // Remove any legacy mirrored/blurred copy left by an older cached viewer script.
      media.parentElement?.querySelectorAll(".tm-story-blur-backdrop").forEach(backdrop=>backdrop.remove());
      // Use one crisp, full-height media layer for both portrait and landscape stories.
      // Landscape media may crop at the sides rather than filling unused space with a blurred duplicate.
      media.classList.add("tm-story-media-main");
      media.style.objectFit="cover";
      media.style.objectPosition="center center";
      media.style.width="100%";
      media.style.height="100%";
      media.style.maxWidth="none";
      media.style.maxHeight="none";
    };
    media.addEventListener(media.tagName==="VIDEO"?"loadedmetadata":"load",applyFit,{once:true});
    if(media.complete || media.readyState>=1) applyFit();
    if(media.tagName!=="VIDEO"){
      const viewer=media.closest(".tm-story-viewer");
      const volumeControl=viewer?.querySelector(".tm-story-volume-control");
      if(volumeControl)volumeControl.hidden=true;
    }
    if(media.tagName==="VIDEO"){
      media.controls=false;media.playsInline=true;media.setAttribute("playsinline","");
      media.setAttribute("controlslist","nodownload noremoteplayback");
      media.disablePictureInPicture=true;
      media.volume=1;
      // Keep the media element unmuted; the browser may still reject audible autoplay.
      const viewer=media.closest(".tm-story-viewer");
      if(viewer){
        let control=viewer.querySelector(".tm-story-volume-control");
        if(!control){
          control=document.createElement("div");
          control.className="tm-story-volume-control";
          control.innerHTML='<button type="button" class="tm-story-volume-button" aria-label="Unmute Story" aria-pressed="false"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 9v6h4l5 4V5L7 9H3Z"/><path class="tm-story-volume-wave" d="M16 9a5 5 0 0 1 0 6m3-9a9 9 0 0 1 0 12"/></svg></button><input class="tm-story-volume-slider" type="range" min="0" max="1" step="0.05" value="1" aria-label="Story volume" />';
          const button=control.querySelector("button");
          const slider=control.querySelector("input");
          const activeVideo=()=>viewer.querySelector("video:not(.tm-story-blur-backdrop)");
          const update=()=>{
            const active=activeVideo();if(!active)return;
            const audible=!active.muted && active.volume>0;
            button.setAttribute("aria-label",audible?"Mute Story":"Unmute Story");
            button.setAttribute("aria-pressed",String(audible));
            button.classList.toggle("is-muted",!audible);
            slider.value=String(active.volume);
          };
          button.addEventListener("click",event=>{
            event.stopPropagation();
            const active=activeVideo();if(!active)return;
            if(active.muted || active.volume===0){active.muted=false;if(active.volume===0)active.volume=1;}
            else active.muted=true;
            if(active.paused && !active.muted)active.play().catch(()=>{});
            update();
          });
          slider.addEventListener("input",event=>{
            event.stopPropagation();
            const active=activeVideo();if(!active)return;
            active.volume=Number(slider.value);
            active.muted=active.volume===0;
            update();
          });
          control.addEventListener("click",event=>event.stopPropagation());
          viewer.appendChild(control);
        }
        control.hidden=media.dataset.storyAutoplayBlocked!=="1";
        if(!media.dataset.storyVolumeWired){
          media.dataset.storyVolumeWired="1";
          media.addEventListener("volumechange",()=>{
            const slider=control.querySelector("input");
            const button=control.querySelector("button");
            if(viewer.querySelector("video:not(.tm-story-blur-backdrop)")!==media)return;
            control.hidden=false;
            const audible=!media.muted && media.volume>0;
            button.setAttribute("aria-label",audible?"Mute Story":"Unmute Story");
            button.setAttribute("aria-pressed",String(audible));
            button.classList.toggle("is-muted",!audible);
            slider.value=String(media.volume);
          });
        }
        const slider=control.querySelector("input");
        const button=control.querySelector("button");
        const audible=!media.muted && media.volume>0;
        button.setAttribute("aria-label",audible?"Mute Story":"Unmute Story");
        button.setAttribute("aria-pressed",String(audible));
        button.classList.toggle("is-muted",!audible);
        slider.value=String(media.volume);
        if(!viewer.dataset.storyVolumeKeysWired){
          viewer.dataset.storyVolumeKeysWired="1";
          document.addEventListener("keydown",event=>{
            const isUp=event.key==="AudioVolumeUp"||event.key==="VolumeUp"||event.keyCode===175;
            const isDown=event.key==="AudioVolumeDown"||event.key==="VolumeDown"||event.keyCode===174;
            if(!isUp&&!isDown)return;
            const active=viewer.querySelector("video:not(.tm-story-blur-backdrop)");
            if(!active)return;
            active.volume=Math.max(0,Math.min(1,active.volume+(isUp?0.1:-0.1)));
            if(active.volume>0)active.muted=false;
            control.hidden=false;
            update();
          },true);
        }
      }
    }
  };
  const apply = viewer => {
    if (!viewer || viewer.dataset.storyRedesign === "1") return;
    viewer.dataset.storyRedesign = "1";
    const progress = viewer.querySelector('[aria-label="Story progress"]');
    if (progress) progress.classList.add("tm-story-progress");
    const header = viewer.querySelector(".tm-story-profile-header");
    const close = viewer.querySelector(".tm-story-close");
    const profile = header?.querySelector("button");
    const discard = [...viewer.querySelectorAll("button")].find(b=>b.textContent.trim()==="Discard Story");
    const viewers = [...viewer.querySelectorAll("button")].find(b => b.getAttribute("aria-label")==="View story viewers");
    const reactions = [...viewer.querySelectorAll("button")].find(b => b.textContent.trim()==="View all reactions");
    const reply = [...viewer.querySelectorAll("button")].find(b => b.getAttribute("aria-label")==="Reply to this Story");
    const hiddenTime = [...viewer.querySelectorAll("p")].find(p=>p.style.display==="none");
    if (header) {
      const time=document.createElement("span");time.className="story-time-ago";
      time.textContent="now";header.appendChild(time);
      if(hiddenTime){
        const update=()=>{const d=new Date(hiddenTime.textContent);if(!Number.isNaN(d.getTime()))time.textContent=ago(d)+" ago";};
        update();new MutationObserver(update).observe(hiddenTime,{childList:true,characterData:true,subtree:true});
      }
      if(profile) profile.remove();
    }
    if (close) close.textContent = "×";
    const menu=document.createElement("button");menu.type="button";menu.className="tm-story-menu";menu.textContent="…";menu.setAttribute("aria-label","Story options");
    const panel=document.createElement("div");panel.className="tm-story-menu-panel";panel.hidden=true;
    const addItem=(label,action,isDiscard=false)=>{if(!action)return;const b=document.createElement("button");b.type="button";b.textContent=label;if(isDiscard)b.dataset.discard="true";b.addEventListener("click",e=>{e.stopPropagation();panel.hidden=true;action.click();});panel.appendChild(b);};
    addItem("View profile",profile);
    const reportMember=document.createElement("button");
    reportMember.type="button";
    reportMember.textContent="Report member";
    reportMember.addEventListener("click",async event=>{
      event.stopPropagation();
      panel.hidden=true;
      const ownerId=viewer.dataset.storyOwnerId;
      if(!ownerId || viewer.dataset.storyOwnerIsSelf==="true" || typeof window.matchReportMember!=="function")return;
      try{
        const submitted=await window.matchReportMember(ownerId,"story");
        if(submitted){reportMember.textContent="✓ Reported";reportMember.disabled=true;}
      } catch(error){console.error("Story report failed:",error);window.alert(error?.message||"Could not submit the report.");}
    });
    panel.appendChild(reportMember);
    menu.addEventListener("click",e=>{
      e.stopPropagation();
      panel.hidden=!panel.hidden;
      reportMember.hidden=viewer.dataset.storyOwnerIsSelf==="true";
      const ownerId=viewer.dataset.storyOwnerId;
      if(!panel.hidden && ownerId && typeof window.matchGetReportState==="function"){
        window.matchGetReportState(ownerId).then(reported=>{
          if(reported){reportMember.textContent="✓ Reported";reportMember.disabled=true;}
        }).catch(error=>console.warn("Could not check Story report status:",error));
      }
    });
    if(discard){
      discard.dataset.discard="true";
      discard.style.cssText="display:block;position:static;width:100%;padding:12px 14px;text-align:left;border:0;border-radius:9px;background:transparent;color:#ffb4a9;font-size:14px";
      discard.addEventListener("click",e=>{e.stopPropagation();panel.hidden=true;});
      panel.appendChild(discard);
    }
    viewer.append(menu,panel);
    viewer.addEventListener("click",e=>{if(!e.target.closest(".tm-story-menu,.tm-story-menu-panel"))panel.hidden=true;});
    if(viewers && viewers.style.display !== "none"){
      viewers.classList.add("tm-story-view-count");
      if(reactions){
        const bar=document.createElement("div");bar.className="tm-story-owner-bar";
        viewers.parentNode.insertBefore(bar,viewers);bar.append(viewers,reactions);
        reactions.classList.add("tm-story-reactions-info");reactions.textContent="Reactions";
      }
    }
    if(reply && reply.style.display !== "none")reply.classList.add("tm-story-reply");
    viewer.querySelectorAll("video,img").forEach(enhanceMedia);
    new MutationObserver(records=>records.forEach(record=>record.addedNodes.forEach(node=>{
      if(node.nodeType!==1)return;
      if(node.matches?.("video,img"))enhanceMedia(node);
      node.querySelectorAll?.("video,img").forEach(enhanceMedia);
    }))).observe(viewer,{childList:true,subtree:true});
  };
  const scan=()=>{
    document.querySelectorAll(".tm-story-viewer").forEach(apply);
    document.querySelectorAll(".tm-story-viewer [data-story-viewers=\"true\"]").forEach(list=>list.classList.add("tm-story-viewers-sheet"));
    document.querySelectorAll("body>div").forEach(panel=>{
      const heading=panel.querySelector("h2");
      if(heading && /^Viewers & reactions/.test(heading.textContent))panel.classList.add("tm-story-reactions-sheet");
      if(panel.querySelector('[data-story-viewers="true"]'))panel.classList.add("tm-story-viewers-sheet");
    });
  };
  new MutationObserver(scan).observe(document.documentElement,{childList:true,subtree:true});
  if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",scan,{once:true});else scan();
})();