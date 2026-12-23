/* The Match Performance Engine — Discover HD card + stable first-card layout
 * Scopes media tuning to Discover only. It does not change profile data or auth.
 * The first card's measured height is frozen after its initial viewport fit so
 * Android browser-chrome/visualViewport changes during scrolling cannot resize it.
 */
(()=>{
 'use strict';
 if(window.__matchPerformanceEngineLoaded)return;
 window.__matchPerformanceEngineLoaded=true;

 const processed=new WeakSet();
 const warmedOrigins=new Set();
 const stabilizedCards=new WeakSet();
 const editorialCards=new WeakSet();
 let discoverList=null;
 let listObserver=null;
 let waitingObserver=null;

 function warmImageOrigin(img){
   const raw=img.currentSrc||img.src;
   if(!raw)return;
   try{
     const url=new URL(raw,document.baseURI);
     if(!/^https?:$/.test(url.protocol)||warmedOrigins.has(url.origin))return;
     warmedOrigins.add(url.origin);
     const link=document.createElement('link');
     link.rel='preconnect';
     link.href=url.origin;
     document.head.appendChild(link);
   }catch(_){}
 }

 function tuneImage(img){
   if(!img)return;
   try{
     img.decoding='async';
     if(!img.hasAttribute('loading'))img.loading='lazy';
     if(!processed.has(img)){
       processed.add(img);
       img.addEventListener('load',()=>{img.dataset.matchImageLoaded='true';},{once:true});
     }
   }catch(_){}
 }

 // The Discover renderer initially fits the card to the visible space. Its
 // visualViewport resize callback can run when Android's browser chrome hides
 // during a scroll, recalculating the card from a different cardRect.top.
 // Capture the first completed fit and prevent scroll-related height changes.
 function stabilizeCardHeight(card){
   if(!card||stabilizedCards.has(card))return;
   stabilizedCards.add(card);
   requestAnimationFrame(()=>requestAnimationFrame(()=>{
     if(!card.isConnected)return;
     const nav=document.getElementById('bottomNavigation');
     const cardTop=card.getBoundingClientRect().top;
     const navTop=nav&&!nav.classList.contains('hidden')?nav.getBoundingClientRect().top:window.innerHeight;
     const stableHeight=Math.max(480,Math.floor(navTop-cardTop-24))+'px';
     card.style.setProperty('height',stableHeight,'important');
     let restoring=false;
     const observer=new MutationObserver(()=>{
       if(!card.isConnected){observer.disconnect();return;}
       if(restoring)return;
       const currentHeight=card.style.getPropertyValue('height');
       if(currentHeight!==stableHeight){
         restoring=true;
         card.style.setProperty('height',stableHeight,'important');
         restoring=false;
       }
     });
     observer.observe(card,{attributes:true,attributeFilter:['style']});
   }));
 }


 function transformEditorialCard(card){
   if(!card||editorialCards.has(card))return;
   // The renderer/card-stack can wrap or move descendants during assembly.
   // Use resilient descendant selectors and retry on later observer passes.
   const photoBox=card.querySelector('.discover-option3-photo');
   const overlay=card.querySelector('.discover-option3-overlay');
   if(!photoBox||!overlay){card.dataset.matchEditorialStatus='waiting-for-card-parts';return;}
   editorialCards.add(card);
   card.dataset.matchEditorialStatus='applied';
   card.classList.add('match-discover-editorial-card');
   photoBox.classList.add('match-discover-editorial-media');
   overlay.classList.add('match-discover-editorial-body');
   const set=(el,prop,value)=>el&&el.style.setProperty(prop,value,'important');
   [['width','100%'],['max-width','100%'],['margin','0'],['border-radius','24px'],['border','1px solid rgba(214,180,110,.38)'],['background','#10100e'],['box-shadow','0 16px 38px rgba(0,0,0,.28)'],['touch-action','pan-y']].forEach(([p,v])=>set(card,p,v));
   [['position','relative'],['inset','auto'],['display','block'],['flex','0 0 auto'],['width','100%'],['height','clamp(300px,52dvh,560px)'],['min-height','300px'],['max-height','560px'],['border-radius','0'],['overflow','hidden']].forEach(([p,v])=>set(photoBox,p,v));
   const photo=photoBox.querySelector('.discover-option3-image');
   [['position','absolute'],['inset','0'],['width','100%'],['height','100%'],['object-fit','contain'],['object-position','center'],['border-radius','0']].forEach(([p,v])=>set(photo,p,v));
   // Keep the existing profile information layered over the bottom of the photo.
   // The action dock remains a sibling below the card, preserving its handlers.
   [['position','absolute'],['inset','auto 0 0 0'],['left','0'],['right','0'],['bottom','0'],['z-index','6'],['display','flex'],['flex-direction','column'],['gap','5px'],['padding','82px 68px 16px 16px'],['background','linear-gradient(180deg,transparent 0%,rgba(0,0,0,.24) 20%,rgba(0,0,0,.82) 62%,#050505 100%)'],['color','#fff'],['pointer-events','none'],['box-sizing','border-box'],['width','100%'],['text-shadow','none']].forEach(([p,v])=>set(overlay,p,v));
   const rewindControl=overlay.querySelector('.discover-rewind-control');
   if(rewindControl)photoBox.prepend(rewindControl);
   const applyEditorialTheme=()=>{
     const dark=!document.body.classList.contains('light-theme');
     const mediaBackdrop=dark?'#0d0b09':'#efe7d8';
     set(photoBox,'background',mediaBackdrop);
     set(photo,'background',mediaBackdrop);
     set(overlay,'background','linear-gradient(180deg,transparent 0%,rgba(0,0,0,.24) 20%,rgba(0,0,0,.82) 62%,#050505 100%)');
     set(overlay,'color','#fff');
     set(overlay.querySelector('h2'),'color','#fff');
     set(overlay.querySelector('.distance'),'color',dark?'#d8c39a':'#6f695d');
     details?.querySelectorAll('*').forEach(el=>set(el,'color',dark?'#f1e8d7':'#241c12'));
     details?.querySelectorAll('.small,.muted,.helper-text,.text-muted,small,[data-helper]').forEach(el=>set(el,'color',dark?'#c7bda9':'#6f695d'));
     overlay.querySelectorAll('.discover-compatibility-badge,.discover-lifestyle-match-badge,.discover-interest-match-badge,.discover-compatibility-explain').forEach(el=>{
       const helper=el.classList.contains('discover-compatibility-explain');
       set(el,'background',dark?(helper?'#242016':'#2a2418'):(helper?'#f8f2e7':'#f7f2e8'));
       set(el,'color',dark?'#f0d79e':(helper?'#6f695d':'#241c12'));
     });
     set(toggle,'background','rgba(8,8,8,.72)');
     set(toggle,'color','#fff');
     set(details,'background',dark?'#242016':'#f7f3eb');
     set(details,'color',dark?'#f1e8d7':'#302b22');
     actions?.querySelectorAll('button').forEach((button,index)=>{
       if(index===0){set(button,'background',dark?'#292824':'#efede8');set(button,'color',dark?'#f2eee5':'#4c4942');}
     });
   };
   const heading=overlay.querySelector('h2');
   [['color','#fff'],['font-size','clamp(25px,6vw,31px)'],['line-height','1.12'],['letter-spacing','-.55px'],['text-shadow','0 2px 14px rgba(0,0,0,.9)'],['margin','0']].forEach(([p,v])=>set(heading,p,v));
   const distance=overlay.querySelector('.distance');
   [['color','#f0d79e'],['font-size','13px'],['font-weight','700'],['text-shadow','0 2px 10px rgba(0,0,0,.9)'],['margin','0 0 3px']].forEach(([p,v])=>set(distance,p,v));
   overlay.querySelectorAll('.discover-compatibility-badge,.discover-lifestyle-match-badge,.discover-interest-match-badge').forEach((el,i)=>{
     [['align-self','flex-start'],['max-width','100%'],['white-space','normal'],['background',i===0?'#f5ead2':'#f7f2e8'],['color','#79591f'],['border','1px solid rgba(180,140,65,.24)'],['box-shadow','none'],['text-shadow','none'],['margin','0 0 3px']].forEach(([p,v])=>set(el,p,v));
   });
   const explain=overlay.querySelector('.discover-compatibility-explain');
   [['align-self','flex-start'],['color','#6f695d'],['background','#f8f2e7'],['margin','0 0 4px']].forEach(([p,v])=>set(explain,p,v));
   const toggle=overlay.querySelector('button[aria-expanded]');
   [['position','absolute'],['top','auto'],['right','16px'],['bottom','16px'],['z-index','12'],['width','42px'],['height','42px'],['min-height','42px'],['margin','0'],['padding','0'],['border','1px solid rgba(255,255,255,.58)'],['border-radius','50%'],['background','rgba(8,8,8,.62)'],['color','#fff'],['box-shadow','0 3px 14px rgba(0,0,0,.28)'],['backdrop-filter','blur(12px)'],['pointer-events','auto']].forEach(([p,v])=>set(toggle,p,v));
   const details=toggle?.nextElementSibling;
   [['max-height','34svh'],['background','rgba(8,8,8,.78)'],['color','#f2eee5'],['backdrop-filter','blur(12px)'],['pointer-events','auto'],['position','absolute'],['left','16px'],['right','16px'],['bottom','68px'],['z-index','13'],['overflow-y','auto'],['border','1px solid rgba(255,255,255,.16)'],['border-radius','14px']].forEach(([p,v])=>set(details,p,v));
   const actions=overlay.querySelector('.discover-floating-actions');
   if(actions){
     [['display','grid'],['grid-template-columns','repeat(3,minmax(0,1fr))'],['gap','9px'],['width','100%'],['margin','7px 0 0'],['padding','0']].forEach(([p,v])=>set(actions,p,v));
     const passButton=actions.querySelector('.btn.secondary');
     const superLikeButton=actions.querySelector('.discover-super-like');
     const likeButton=actions.querySelector('.btn.primary');
     const styleButton=(button,label,background,border,color)=>{
       if(!button)return;
       button.textContent=label;
       [['width','100%'],['min-width','0'],['max-width','none'],['border-radius','14px'],['font-size','13px'],['box-shadow','none'],['padding','0 5px']].forEach(([p,v])=>set(button,p,v));
       [['background',background],['border',border],['color',color]].forEach(([p,v])=>set(button,p,v));
     };
     styleButton(passButton,'✕ Pass','#292824','1px solid #4a463d','#f2eee5');
     styleButton(superLikeButton,'✦ Super Like','linear-gradient(135deg,#f4dfad,#c99b4b)','1px solid #d2aa62','#33230b');
     styleButton(likeButton,'♥ Like','linear-gradient(135deg,#f4dfad,#c99b4b)','1px solid #d2aa62','#33230b');
   }
   applyEditorialTheme();
 }

 function addCardPresentation(card){
   if(!card)return;
   card.classList.add('match-discover-hd-card');
   transformEditorialCard(card);
   stabilizeCardHeight(card);
   const img=card.querySelector('img');
   if(!img)return;
   img.classList.add('match-discover-hd-photo');
   tuneImage(img);
 }


 function installEditorialPresentation(){
   if(document.getElementById('match-discover-editorial-styles'))return;
   const style=document.createElement('style');
   style.id='match-discover-editorial-styles';
   style.textContent=[
     '#discover .discover-page-heading{margin-bottom:10px!important;}',
     '#discover #storiesSection{margin-bottom:10px!important;}',








     '#discover .match-discover-editorial-media{height:clamp(300px,52dvh,560px)!important;min-height:300px!important;max-height:560px!important;background:#0d0b09!important;}',
     '#discover .match-discover-editorial-body{background:#fffdf8!important;color:#211f1b!important;}',
     '#discover .match-discover-editorial-body h2{color:#211f1b!important;}',
     '#discover .match-discover-editorial-body .distance{color:#75684f!important;}',
     '#discover .match-discover-editorial-body .discover-photo-count{top:14px!important;right:14px!important;}',
     '#discover .match-discover-editorial-body .discover-floating-actions button{font-size:24px!important;}',
     '#discover .discover-profile-card-stack{padding-bottom:12px!important;margin-bottom:8px!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-card{background:#171612!important;border-color:rgba(214,180,110,.36)!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-body{background:linear-gradient(155deg,#1c1a15,#11100d)!important;color:#f5f0e6!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-body h2{color:#f8f3e8!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-body .distance{color:#d8c39a!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-body .discover-compatibility-badge,body:not(.light-theme) #discover .match-discover-editorial-body .discover-lifestyle-match-badge,body:not(.light-theme) #discover .match-discover-editorial-body .discover-interest-match-badge{background:#2a2418!important;color:#f0d79e!important;border-color:rgba(214,180,110,.3)!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-body button[aria-expanded],body:not(.light-theme) #discover .match-discover-editorial-body .discover-compatibility-explain{background:#242016!important;color:#e7cc91!important;border-color:rgba(214,180,110,.34)!important;}',
     'body:not(.light-theme) #discover .match-discover-editorial-body .discover-floating-actions button:first-child{background:#292824!important;color:#f2eee5!important;border-color:#4a463d!important;}',

   ].join('');
   (document.head||document.documentElement).appendChild(style);
 }

 function installPresentation(){
   if(document.getElementById('match-discover-hd-styles'))return;
   const style=document.createElement('style');
   style.id='match-discover-hd-styles';
   style.textContent=
     '#profileList .match-discover-hd-card{width:100%;max-width:100%;}'+
     '#profileList .match-discover-hd-photo{display:block;width:100%;height:clamp(440px,72svh,780px);max-height:780px;object-fit:cover;object-position:center center;image-rendering:auto;}'+
     '#discover #profileList > .discover-option3-card .discover-option3-overlay{box-sizing:border-box!important;padding:clamp(78px,12vh,108px) 16px max(18px,env(safe-area-inset-bottom))!important;gap:5px!important;}'+
     '#discover #profileList > .discover-option3-card .discover-option3-overlay h2{max-width:100%!important;margin:0 0 7px!important;line-height:1.12!important;overflow-wrap:anywhere!important;}'+
     '#discover #profileList > .discover-option3-card .discover-option3-overlay .distance{display:inline-flex!important;align-self:flex-start!important;max-width:100%!important;box-sizing:border-box!important;margin:0 0 10px!important;padding:6px 10px!important;border:1px solid rgba(239,211,148,.38)!important;border-radius:999px!important;background:rgba(0,0,0,.76)!important;color:#ffe5ad!important;font-size:13px!important;line-height:1.35!important;text-shadow:0 1px 8px rgba(0,0,0,.95)!important;}'+
     '#discover #profileList > .discover-option3-card .discover-floating-actions{display:flex!important;flex:0 0 auto!important;align-items:center!important;justify-content:center!important;gap:clamp(10px,3.5vw,18px)!important;width:100%!important;margin:13px 0 4px!important;padding:4px 0 max(4px,env(safe-area-inset-bottom))!important;box-sizing:border-box!important;}'+
     '#discover #profileList > .discover-option3-card .discover-floating-actions > button{width:clamp(58px,18vw,72px)!important;min-width:clamp(58px,18vw,72px)!important;max-width:clamp(58px,18vw,72px)!important;padding:0!important;}'+
     '@media(max-height:700px){#discover #profileList > .discover-option3-card .discover-option3-overlay{padding-top:68px!important;padding-left:13px!important;padding-right:13px!important;}#discover #profileList > .discover-option3-card .discover-floating-actions{margin-top:8px!important;}}'+
     '@media(max-width:600px){#profileList .match-discover-hd-photo{height:clamp(460px,69svh,740px);max-height:740px;}}'+
     '@media(min-width:900px){#profileList .match-discover-hd-card{margin-inline:auto;}}';
   (document.head||document.documentElement).appendChild(style);
 }


 function tuneDiscoverHeaderEventsButton(){
   const discover=document.getElementById('discover');
   const eventsButton=document.getElementById('openEventsFromDiscover');
   if(!discover||!eventsButton)return;
   const headingActions=discover.querySelector('.discover-header-actions');
   if(headingActions){
     if(eventsButton.parentElement!==headingActions)headingActions.prepend(eventsButton);
     eventsButton.classList.remove('match-discover-events-button');
     eventsButton.setAttribute('aria-label','Open events');
     headingActions.style.setProperty('display','flex','important');
     headingActions.style.setProperty('align-items','center','important');
     headingActions.style.setProperty('gap','8px','important');
   }
 }
 function tuneDiscover(){
   if(!discoverList)return;
   installPresentation();
   installEditorialPresentation();
   tuneDiscoverHeaderEventsButton();
   const cards=discoverList.querySelectorAll('.member-card,.discover-option3-card');
   cards.forEach(addCardPresentation);
   prioritizeFirstCard();
 }

 function prioritizeFirstCard(){
   if(!discoverList)return;
   const card=discoverList.querySelector('.member-card,.discover-option3-card');
   if(!card)return;
   addCardPresentation(card);
   const img=card.querySelector('img');
   if(!img)return;
   try{
     img.loading='eager';
     img.fetchPriority='high';
     img.decoding='async';
     warmImageOrigin(img);
   }catch(_){}
 }

 function attachDiscoverList(){
   const list=document.getElementById('profileList');
   if(!list||list===discoverList)return;
   if(listObserver)listObserver.disconnect();
   discoverList=list;
   tuneDiscover();
   listObserver=new MutationObserver(()=>tuneDiscover());
   listObserver.observe(discoverList,{childList:true,subtree:true,attributes:true,attributeFilter:['src','srcset']});
   if(waitingObserver){waitingObserver.disconnect();waitingObserver=null;}
 }


 function loadSponsoredDiscoverModule(){
   if(!document.getElementById('discover')||window.__matchSponsoredLoaderStarted)return;
   window.__matchSponsoredLoaderStarted=true;
   const configScript=document.createElement('script');
   configScript.src='sponsored-advertising-config.js';
   configScript.async=true;
   configScript.onload=()=>{
     const config=window.MATCH_SPONSORED_AD_CONFIG||{};
     if(config.enabled!==true||!config.advertiserSupabaseUrl||!config.publishableKey)return;
     if(document.querySelector('script[data-match-sponsored-integration]'))return;
     const script=document.createElement('script');
     script.src='sponsored-discover-integration.js';
     script.async=true;
     script.dataset.matchSponsoredIntegration='true';
     document.head.appendChild(script);
   };
   document.head.appendChild(configScript);
 }

 function start(){
   loadSponsoredDiscoverModule();
   attachDiscoverList();
   const syncEditorialCardTheme=(card)=>{
     const panel=card?.querySelector('.match-discover-editorial-body');
     if(!panel)return;
     const light=document.body.classList.contains('light-theme');
     const setTheme=(el,property,value)=>el?.style.setProperty(property,value,'important');
     const surface=light?'#fffdf8':'#15130f';
     const inset=light?'#f7f3eb':'#211e18';
     setTheme(card,'background',surface);
     setTheme(panel,'background',light?'#fffdf8':'linear-gradient(155deg,#1b1915,#100f0d)');
     setTheme(panel,'color',light?'#211f1b':'#f5f0e6');
     const heading=panel.querySelector('h2');
     setTheme(heading,'color',light?'#211f1b':'#f8f3e8');
     const distance=panel.querySelector('.distance');
     setTheme(distance,'color',light?'#75684f':'#d8c39a');
     const toggle=panel.querySelector('button[aria-expanded]');
     setTheme(toggle,'background',inset);
     setTheme(toggle,'color',light?'#6e501d':'#e7cc91');
     const details=toggle?.nextElementSibling;
     setTheme(details,'background',inset);
     setTheme(details,'color',light?'#302b22':'#f1e8d7');
     const explain=panel.querySelector('.discover-compatibility-explain');
     setTheme(explain,'background',inset);
     setTheme(explain,'color',light?'#76571f':'#e5d3ae');
     const actions=panel.querySelector('.discover-floating-actions');
     setTheme(actions,'background','transparent');
     setTheme(actions,'color',light?'#211f1b':'#f5f0e6');
   };
   const syncAllEditorialCardThemes=()=>discoverList?.querySelectorAll('.match-discover-editorial-card').forEach(syncEditorialCardTheme);
   const themeObserver=new MutationObserver(syncAllEditorialCardThemes);
   themeObserver.observe(document.body,{attributes:true,attributeFilter:['class']});
   syncAllEditorialCardThemes();
   if(!discoverList){
     waitingObserver=new MutationObserver(()=>attachDiscoverList());
     waitingObserver.observe(document.documentElement,{childList:true,subtree:true});
   }
 }

 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',start,{once:true});
 else start();

 window.MatchPerformanceEngine={
   version:'1.4-discover-stable-card-layout',
   targetFirstCardMs:2000,
   status:'Discover first photo prioritized; card height held steady during scroll; distance and action spacing refined',
   refresh:()=>{attachDiscoverList();tuneDiscover();}
 };
})();
