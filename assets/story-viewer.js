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
      const portrait=h>=w;
      media.style.objectFit=portrait?"cover":"contain";
      if(!portrait){
        const area=media.parentElement;
        if(area && !area.querySelector(".tm-story-blur-backdrop")){
          const back=media.cloneNode(false);
          back.removeAttribute("controls");back.removeAttribute("id");
          back.className="tm-story-blur-backdrop";back.muted=true;back.autoplay=true;back.loop=true;back.removeAttribute("src");
          back.src=media.currentSrc||media.src;if(back.tagName==="VIDEO")back.play().catch(()=>{});
          area.insertBefore(back,media);
        }
      }
    };
    media.addEventListener(media.tagName==="VIDEO"?"loadedmetadata":"load",applyFit,{once:true});
    if(media.complete || media.readyState>=1) applyFit();
    if(media.tagName==="VIDEO"){
      media.controls=false;media.playsInline=true;media.setAttribute("playsinline","");
      media.setAttribute("controlslist","nodownload noremoteplayback");
      media.disablePictureInPicture=true;
      media.muted=true;
      if(!media.parentElement.querySelector(".tm-story-mute")){
        const mute=document.createElement("button");mute.type="button";mute.className="tm-story-mute";
        mute.textContent="🔇";mute.setAttribute("aria-label","Unmute story");
        mute.style.cssText="position:absolute;right:16px;top:calc(82px + env(safe-area-inset-top,0px));z-index:32;width:40px;height:40px;border:1px solid #ffffff55;border-radius:50%;background:#0008;color:white;font-size:18px";
        mute.addEventListener("click",e=>{e.stopPropagation();media.muted=!media.muted;mute.textContent=media.muted?"🔇":"🔊";mute.setAttribute("aria-label",media.muted?"Unmute story":"Mute story");});
        media.parentElement.appendChild(mute);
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
    if(discard){
      discard.dataset.discard="true";
      discard.style.cssText="display:block;position:static;width:100%;padding:12px 14px;text-align:left;border:0;border-radius:9px;background:transparent;color:#ffb4a9;font-size:14px";
      discard.addEventListener("click",e=>{e.stopPropagation();panel.hidden=true;});
      panel.appendChild(discard);
    }
    menu.addEventListener("click",e=>{e.stopPropagation();panel.hidden=!panel.hidden;});
    viewer.append(menu,panel);
    viewer.addEventListener("click",e=>{if(!e.target.closest(".tm-story-menu,.tm-story-menu-panel"))panel.hidden=true;});
    if(viewers){
      viewers.classList.add("tm-story-view-count");
      if(reactions){
        const bar=document.createElement("div");bar.className="tm-story-owner-bar";
        viewers.parentNode.insertBefore(bar,viewers);bar.append(viewers,reactions);
        reactions.classList.add("tm-story-reactions-info");reactions.textContent="Reactions";
      }
    }
    if(reply)reply.classList.add("tm-story-reply");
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