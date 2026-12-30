(() => {
  "use strict";
  if (window.__tmBackNavigationReady) return;
  window.__tmBackNavigationReady = true;
  const path=()=>location.pathname+location.search+location.hash;
  const visible=el=>!!el&&el.isConnected&&!el.classList.contains("hidden")&&getComputedStyle(el).display!=="none"&&getComputedStyle(el).visibility!=="hidden";
  const selector='[role="dialog"],[aria-modal="true"],.modal:not(.hidden),.sheet:not(.hidden),.bottom-sheet:not(.hidden),.tm-story-viewer,#chatMediaFullViewer,#tmEventFlyerViewer,#chatMediaPreview';
  const overlayStack=[];let closingFromUi=false;let overlayDismissedByPop=false;let replayingProfileBack=false;let trackedPage=document.querySelector("main > .panel:not(.hidden)")?.id||"discover";let loggedOut=!hasUser();let profileDirty=false;let profileBaseline="";
  const isPublic=id=>["welcome","onboarding","auth","reset"].includes(id);
  const hasUser=()=>typeof currentUser!=="undefined"&&!!currentUser;
  const page=()=>document.querySelector("main > .panel:not(.hidden)")?.id||trackedPage;
  const setPage=id=>{trackedPage=id;};
  const push=(kind,data={})=>history.pushState(Object.assign({tmBackNavigation:true,kind},data),"",path());
  const getOverlays=()=>[...document.querySelectorAll(selector)].filter(visible);
  function closeOverlay(el){
    if(!el||!el.isConnected)return;
    const close=el.querySelector('.tm-story-close,[aria-label*="Close" i],[aria-label*="Dismiss" i],[data-dismiss],[data-close],.modal-close,.close');
    if(close&&close!==el){close.click();return;}
    el.classList.add("hidden");el.setAttribute("aria-hidden","true");
  }
  function syncOverlays(){
    const now=getOverlays();
    for(const el of now){if(overlayStack.some(x=>x.el===el))continue;const item={el,id:el.id||String(el.className||"overlay")};overlayStack.push(item);push("overlay",{overlayId:item.id});}
    for(let i=overlayStack.length-1;i>=0;i--){const item=overlayStack[i];if(item.el.isConnected&&visible(item.el))continue;overlayStack.splice(i,1);if(overlayDismissedByPop){overlayDismissedByPop=false;}else if(closingFromUi){closingFromUi=false;}else{closingFromUi=true;history.back();}}
  }
  new MutationObserver(()=>queueMicrotask(syncOverlays)).observe(document.documentElement,{subtree:true,childList:true,attributes:true,attributeFilter:["class","style","aria-hidden","open"]});
  const form=document.getElementById("profileForm");
  const snapshot=()=>form?[...form.elements].map(el=>(el.name||el.id)+":"+(el.type==="checkbox"||el.type==="radio"?el.checked:el.value)).join("|"):"";
  profileBaseline=snapshot();
  if(form){form.addEventListener("input",()=>profileDirty=true);form.addEventListener("change",()=>profileDirty=true);form.addEventListener("submit",()=>setTimeout(()=>{profileBaseline=snapshot();profileDirty=false;},0));}
  function confirmEditLeave(){if(!form||!document.getElementById("profile")?.classList.contains("profile-edit-mode")||!profileDirty||snapshot()===profileBaseline)return true;return confirm("You have unsaved profile changes. Leave without saving?");}
  const originalShow=window.show;
  if(typeof originalShow==="function"){
    window.show=function(id,addToHistory=true){
      const from=page();
      if(isPublic(id)&&!hasUser()){history.replaceState({tmBackNavigation:true,kind:"root",page:id},"",path());overlayStack.length=0;loggedOut=true;}
      else if(from&&from!==id&&addToHistory!==false){if(!confirmEditLeave())return;if(!isPublic(from))push("page",{page:id,from:from,to:id});else history.replaceState({tmBackNavigation:true,kind:"root",page:id},"",path());}
      const result=originalShow.call(this,id,false);setPage(id);return result;
    };
  }
  function returnToMessages(){
    if(typeof window.leaveChatPage==="function")void window.leaveChatPage();
    (window.show||originalShow)?.("messages",false);
    if(typeof window.loadMyConversations==="function")void window.loadMyConversations();
  }
  async function handleBack(event){
    if(closingFromUi){closingFromUi=false;return;}
    const overlays=getOverlays();
    if(overlays.length){closingFromUi=true;closeOverlay(overlays[overlays.length-1]);return;}
    const active=page();
    if(active==="chatPage"){returnToMessages();return;}
    if(active==="profile"&&document.getElementById("profile")?.classList.contains("profile-edit-mode")){
      const steps=[...document.querySelectorAll("#profileForm [data-profile-step]")];const current=steps.find(x=>!x.hidden);const n=Number(current?.dataset.profileStep||1);
      if(n>1){replayingProfileBack=true;document.querySelector("#profileForm [data-profile-back]")?.click();replayingProfileBack=false;return;}
      if(!confirmEditLeave()){push("page",{from:"profile",to:"profile"});return;}
    }
    const previous=event.state?.page;
    if(previous&&!isPublic(previous)&&hasUser()){(window.show||originalShow)?.(previous,false);setPage(previous);if(previous==="messages"&&typeof window.loadMyConversations==="function")void window.loadMyConversations();return;}
    if(active==="discover")return;
    if(!hasUser()&&!isPublic(active)){(window.show||originalShow)?.("auth",false);setPage("auth");loggedOut=true;}
  }
  addEventListener("popstate",event=>{void handleBack(event);});\n  // Keep the browser history page marker synchronized if another feature changes pages.\n  addEventListener("match:page-shown",event=>{const id=event.detail?.page;if(id)setPage(id);});
  history.replaceState({tmBackNavigation:true,kind:"root",page:page()},"",path());
  addEventListener("match:profile-loaded",()=>{profileBaseline=snapshot();profileDirty=false;});
  addEventListener("match:logged-out",()=>{loggedOut=true;overlayStack.length=0;history.replaceState({tmBackNavigation:true,kind:"root",page:"auth"},"",path());});
  document.addEventListener("click",event=>{
    const next=event.target.closest("#profileForm [data-profile-next]");
    if(next){push("page",{page:"profile",from:"profile",to:"profile",profileStep:"next"});return;}
    const back=event.target.closest("#profileForm [data-profile-back]");
    if(back&&Number(document.querySelector("#profileForm [data-profile-step]:not([hidden])")?.dataset.profileStep||1)>1&&!replayingProfileBack){event.preventDefault();event.stopImmediatePropagation();history.back();return;}
    const close=event.target.closest("#backFromChatPage");
    if(close&&history.state?.kind==="page"){event.preventDefault();event.stopImmediatePropagation();history.back();}
  },true);
})();