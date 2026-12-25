/* The Match — audited administrator chat review. */
(function(){
 "use strict";
 const db=window.db;
 if(!db)return;
 const style=document.createElement("style");
 style.textContent=`
 #tmAdminChatDialog{position:fixed;inset:0;z-index:200000;display:none;align-items:center;justify-content:center;padding:12px;background:rgba(0,0,0,.78)}
 #tmAdminChatDialog.open{display:flex}
 #tmAdminChatDialog .tm-chat-shell{width:min(100%,900px);max-height:92dvh;display:flex;flex-direction:column;overflow:hidden;border:1px solid #8c7040;border-radius:20px;background:#101014;color:#f8f5ef;box-shadow:0 24px 80px #0009}
 #tmAdminChatDialog .tm-chat-head{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:16px;border-bottom:1px solid #343039}
 #tmAdminChatDialog h2{margin:0;font-size:20px}
 #tmAdminChatDialog .tm-chat-tools{display:flex;flex-wrap:wrap;gap:8px;padding:12px 16px}
 #tmAdminChatDialog input{flex:1;min-width:180px;padding:12px;border-radius:10px;border:1px solid #5b5660;background:#1d1b22;color:#fff}
 #tmAdminChatDialog select{min-width:170px;max-width:100%;padding:12px;border-radius:10px;border:1px solid #5b5660;background:#1d1b22;color:#fff}
 #tmAdminChatDialog button{padding:10px 14px;border:1px solid #7c6743;border-radius:10px;background:#25222a;color:#fff}
 #tmAdminChatDialog .tm-chat-notice{margin:0;padding:0 16px 12px;color:#d7c8a8;font-size:12px;line-height:1.5}
 #tmAdminChatDialog .tm-chat-results{overflow:auto;padding:0 16px 16px}
 #tmAdminChatDialog .tm-chat-message{padding:12px 0;border-top:1px solid #302d34}
 #tmAdminChatDialog .tm-chat-message strong{display:block;color:#f0d18d;font-size:14px}
 #tmAdminChatDialog .tm-chat-message time{display:block;margin:4px 0;color:#a9a3ad;font-size:11px}
 #tmAdminChatDialog .tm-chat-message p{margin:0;white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.5}
 body.light-theme #tmAdminChatDialog .tm-chat-shell{background:#fff;color:#24202a}
 body.light-theme #tmAdminChatDialog .tm-chat-message p{color:#24202a}
 `;
 document.head.appendChild(style);
 let dialog=null,search=null,reason=null,results=null,before=null,loading=false,adminCheckInProgress=false,adminCheckAttempted=false;
 function makeDialog(){
  if(dialog)return;
  dialog=document.createElement("div");dialog.id="tmAdminChatDialog";
  dialog.innerHTML='<section class="tm-chat-shell" role="dialog" aria-modal="true" aria-labelledby="tmAdminChatTitle"><header class="tm-chat-head"><h2 id="tmAdminChatTitle">Private chat review</h2><button type="button" data-close>Close</button></header><div class="tm-chat-tools"><input type="search" maxlength="200" placeholder="Search names, member IDs or message text" aria-label="Search all chats"><select aria-label="Reason for chat review"><option value="routine_safety_review">Routine safety review</option><option value="member_report">Member report</option><option value="support_request">Member support</option><option value="moderation_investigation">Moderation investigation</option><option value="compliance_review">Compliance review</option></select><button type="button" data-search>Search</button></div><p class="tm-chat-notice">Restricted administrator access. Choose a review purpose before searching; every request and its purpose are recorded in the audit log. Members are informed in the privacy notice that authorised administrators may review chats. These chats are not end-to-end encrypted.</p><div class="tm-chat-results" aria-live="polite">Search or load recent messages.</div><div style="padding:12px 16px;border-top:1px solid #343039"><button type="button" data-more>Load older messages</button></div></section>';
  document.body.appendChild(dialog);
  search=dialog.querySelector("input");reason=dialog.querySelector("select");results=dialog.querySelector(".tm-chat-results");
  dialog.querySelector("[data-close]").onclick=()=>dialog.classList.remove("open");
  document.addEventListener("keydown",e=>{if(e.key==="Escape")dialog.classList.remove("open");});
  dialog.addEventListener("click",e=>{if(e.target===dialog)dialog.classList.remove("open");});
  dialog.querySelector("[data-search]").onclick=()=>{before=null;load(true);};
  dialog.querySelector("[data-more]").onclick=()=>load(false);
 }
 async function load(reset){
  if(loading)return;loading=true;
  if(reset)before=null;
  const button=dialog.querySelector("[data-more]");button.disabled=true;
  if(reset)results.textContent="Loading private messages…";
  try{
   const {data,error}=await db.rpc("admin_list_chat_messages",{p_search:search.value.trim()||null,p_before:before?.created_at||null,p_before_id:before?.id||null,p_limit:50,p_reason:reason.value});
   if(error)throw error;
   const rows=data||[];
   if(reset)results.replaceChildren();
   if(!rows.length&&reset){results.textContent="No messages found.";button.hidden=true;return;}
   rows.forEach(row=>{
    const item=document.createElement("article");item.className="tm-chat-message";
    const heading=document.createElement("strong");heading.textContent=row.sender_name+" → "+row.receiver_name;
    const time=document.createElement("time");time.textContent=new Date(row.created_at).toLocaleString();
    const body=document.createElement("p");body.textContent=row.message_body||"[No text content]";
    item.append(heading,time,body);results.appendChild(item);
   });
   if(rows.length)before={created_at:rows[rows.length-1].created_at,id:rows[rows.length-1].message_id};
   button.hidden=rows.length<50;
  }catch(error){results.textContent="Chat review unavailable: "+(error?.message||"Please try again.");button.hidden=true;}
  finally{loading=false;button.disabled=false;}
 }

 window.MatchAdminChatReview = {
  async openForMember(memberId){
   if(!memberId)throw new Error("A member ID is required.");
   const {data,error}=await db.rpc("is_match_admin");
   if(error)throw error;
   if(data!==true)throw new Error("Administrator access denied.");
   makeDialog();
   search.value=String(memberId);
   reason.value="member_report";
   dialog.classList.add("open");
   await load(true);
  }
 };
 let storageDialog=null,storageButton=null,storageBusy=false;
 function makeStorageDialog(){
  if(storageDialog)return;
  const css=document.createElement("style");
  css.textContent="#tmB2AuditDialog{position:fixed;inset:0;z-index:200001;display:none;align-items:center;justify-content:center;padding:12px;background:#000c}#tmB2AuditDialog.open{display:flex}#tmB2AuditDialog section{width:min(100%,980px);max-height:92dvh;display:flex;flex-direction:column;background:#111;color:#fff;border:1px solid #987b45;border-radius:16px;overflow:hidden}#tmB2AuditDialog header{display:flex;justify-content:space-between;align-items:center;padding:14px;border-bottom:1px solid #444}#tmB2AuditDialog pre{overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere;padding:14px;font-size:12px}#tmB2AuditDialog button{padding:9px 12px;border-radius:9px;border:1px solid #987b45;background:#29252d;color:white}";
  document.head.appendChild(css);
  storageDialog=document.createElement("div");storageDialog.id="tmB2AuditDialog";
  storageDialog.innerHTML='<section role="dialog" aria-modal="true" aria-label="Read-only Backblaze storage audit"><header><strong>Backblaze storage audit — read only</strong><button type="button" data-close>Close</button></header><div style="padding:12px 14px">This report checks B2 existence, source provenance and exact file-size matches. It does not delete or modify anything.</div><pre aria-live="polite">Tap Run audit to begin.</pre><footer style="padding:12px 14px"><button type="button" data-run>Run read-only audit</button> <button type="button" data-copy>Copy report</button></footer></section>';
  document.body.appendChild(storageDialog);
  storageDialog.querySelector("[data-close]").onclick=()=>storageDialog.classList.remove("open");
  storageDialog.querySelector("[data-run]").onclick=runStorageAudit;
  storageDialog.querySelector("[data-copy]").onclick=()=>{const report=storageDialog.querySelector("pre").textContent||"";if(navigator.clipboard?.writeText)navigator.clipboard.writeText(report).catch(()=>{});};
  storageDialog.addEventListener("click",e=>{if(e.target===storageDialog)storageDialog.classList.remove("open");});
 }
 async function runStorageAudit(){
  if(storageBusy)return;
  storageBusy=true;
  const pre=storageDialog.querySelector("pre"),run=storageDialog.querySelector("[data-run]");
  run.disabled=true;pre.textContent="Running read-only audit. Please keep this screen open…";
  try{
   const {data,error}=await db.functions.invoke("b2-storage-cleanup",{body:{action:"dry-run"}});
   if(error)throw error;
   pre.textContent=JSON.stringify(data,null,2);
  }catch(error){pre.textContent="Audit failed: "+(error?.message||String(error))+"\nNo files were deleted or changed.";}
  finally{storageBusy=false;run.disabled=false;}
 }
 async function attachAdminControl(){
  const panel=document.getElementById("adminPanel");
  if(!panel||panel.querySelector("[data-open-admin-chat-review]")||adminCheckInProgress||adminCheckAttempted)return;
  const actions=panel.querySelector(".admin-top-actions")||panel.querySelector(".admin-topbar");
  // The admin panel can render its toolbar after the panel itself. Wait for the
  // toolbar before checking/locking the one-time admin-control attachment.
  if(!actions)return;
  adminCheckInProgress=true;
  try{
   const {data,error}=await db.rpc("is_match_admin");
   if(error){console.warn("Admin access check unavailable",error);return;}
   if(data!==true){adminCheckAttempted=true;return;}
   makeDialog();
   const button=document.createElement("button");button.type="button";button.dataset.openAdminChatReview="true";
   button.textContent="Chat review";button.className="admin-refresh-button";
   button.addEventListener("click",()=>{dialog.classList.add("open");before=null;load(true);});
   actions.appendChild(button);
   makeStorageDialog();
   storageButton=document.createElement("button");storageButton.type="button";storageButton.textContent="Storage audit (read-only)";storageButton.className="admin-refresh-button";
   storageButton.addEventListener("click",()=>storageDialog.classList.add("open"));
   actions.appendChild(storageButton);
  }catch(error){
   adminCheckAttempted=true;
   console.warn("Admin chat review access check unavailable",error);
  }finally{
   adminCheckInProgress=false;
  }
 }
 function watch(){
  attachAdminControl().catch(error=>console.warn("Admin chat review control unavailable",error));
 }
 if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",watch,{once:true});else watch();
 const observer=new MutationObserver(watch);observer.observe(document.documentElement,{childList:true,subtree:true});
 db.auth.onAuthStateChange((event,session)=>{
  if(event==="SIGNED_IN"&&session?.user){
   adminCheckAttempted=false;
   watch();
  }
 });
})();
