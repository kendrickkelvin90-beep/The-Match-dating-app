(() => {
  "use strict";
  const apply = viewer => {
    if (!viewer || viewer.dataset.storyRedesign === "1") return;
    viewer.dataset.storyRedesign = "1";
    const progress = viewer.querySelector('[aria-label="Story progress"]');
    if (progress) progress.classList.add("tm-story-progress");
    const header = viewer.querySelector(".tm-story-profile-header");
    const close = viewer.querySelector(".tm-story-close");
    const profile = header?.querySelector("button");
    const discard = viewer.querySelector('button:not(.tm-story-close)');
    const viewers = [...viewer.querySelectorAll("button")].find(b => b.getAttribute("aria-label")==="View story viewers");
    const reactions = [...viewer.querySelectorAll("button")].find(b => b.textContent.trim()==="View all reactions");
    const reply = [...viewer.querySelectorAll("button")].find(b => b.textContent.trim()==="Reply to Story");
    if (header) {
      const time = document.createElement("span");
      time.className = "story-time-ago";
      time.textContent = "Story";
      header.appendChild(time);
      if (profile) profile.remove();
    }
    if (close) close.textContent = "×";
    const menu = document.createElement("button");
    menu.type="button"; menu.className="tm-story-menu"; menu.textContent="…";
    menu.setAttribute("aria-label","Story options");
    const panel=document.createElement("div");
    panel.className="tm-story-menu-panel"; panel.hidden=true;
    const addMenuItem=(label,action,isDiscard=false)=>{
      if(!action)return;
      const b=document.createElement("button");b.type="button";b.textContent=label;
      if(isDiscard)b.dataset.discard="true";
      b.addEventListener("click",e=>{e.stopPropagation();panel.hidden=true;action.click();});
      panel.appendChild(b);
    };
    addMenuItem("View profile",profile);
    if(discard && discard.textContent.trim()==="Discard Story") addMenuItem("Discard Story",discard,true);
    menu.addEventListener("click",e=>{e.stopPropagation();panel.hidden=!panel.hidden;});
    viewer.append(menu,panel);
    viewer.addEventListener("click",e=>{if(!e.target.closest(".tm-story-menu,.tm-story-menu-panel"))panel.hidden=true;});
    if(discard) discard.remove();
    if(viewers){
      viewers.classList.add("tm-story-view-count");
      viewers.textContent="◉ 0 views";
      if(reactions){
        const bar=document.createElement("div");bar.className="tm-story-owner-bar";
        viewers.parentNode.insertBefore(bar,viewers);bar.append(viewers,reactions);
        reactions.classList.add("tm-story-reactions-info");reactions.textContent="Reactions";
      }
    }
    if(reply) reply.classList.add("tm-story-reply");
    const mediaArea=[...viewer.children].find(el=>el.style?.position==="absolute" && el.style?.inset==="0px" && el.querySelector("img,video"));
    if(mediaArea){
      const media=mediaArea.querySelector("img,video");
      if(media){media.classList.add("tm-story-media-main");media.style.objectFit="cover";}
    }
  };
  const scan=()=>document.querySelectorAll(".tm-story-viewer").forEach(apply);
  new MutationObserver(scan).observe(document.documentElement,{childList:true,subtree:true});
  if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",scan,{once:true});else scan();
})();