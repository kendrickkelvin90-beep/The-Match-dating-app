(() => {
  "use strict";
  // The main app exposes Supabase as a top-level lexical `const db`, not window.client.
  // Classic scripts share the global lexical environment, so reuse that same client.
  if (typeof db === "undefined" || !db) {
    console.error("Coin wallet could not find the app Supabase client.");
    return;
  }
  const client = db;
  const STORE_ITEMS = [
    {code:"super_like_1",name:"1 Super Like",cost:10,quantity:1},
    {code:"super_like_5",name:"5 Super Likes",cost:45,quantity:5},
    {code:"extra_likes_10",name:"10 Extra Likes",cost:30,quantity:10},
    {code:"extra_likes_30",name:"30 Extra Likes",cost:75,quantity:30},
    {code:"profile_boost_24h",name:"Profile Boost · 24 hours",cost:40,quantity:1},
    {code:"profile_boost_3",name:"3 Profile Boosts",cost:100,quantity:3},
    {code:"priority_7d",name:"Priority Visibility · 7 days",cost:100,quantity:1},
    {code:"priority_30d",name:"Priority Visibility · 30 days",cost:250,quantity:1},
    {code:"decorative_badge",name:"Special Profile Badge",cost:100,quantity:1},
    {code:"animated_effect",name:"Animated Profile Effect",cost:150,quantity:1}
  ];
  const PACKS = [
    ["starter_50","Starter","50 coins","₦1,000"],
    ["popular_120","Popular","120 coins","₦2,000"],
    ["value_260","Value","260 coins","₦4,000"],
    ["bundle_700","Premium Bundle","700 coins","₦10,000"],
    ["ultimate_1500","Ultimate Bundle","1,500 coins","₦20,000"]
  ];
  const esc = value => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
  const money = value => "₦" + Number(value || 0).toLocaleString("en-NG");
  const style = document.createElement("style");
  style.textContent = `
    #coinWalletPage{color:#f5f2ed;padding:18px 0 110px;background:radial-gradient(ellipse at 12% 0%,rgba(70,150,143,.13),transparent 45%)}
    #coinWalletPage .cw-shell{max-width:760px;margin:auto;padding:0 14px}
    #coinWalletPage .cw-hero{position:relative;overflow:hidden;padding:24px;border:1px solid rgba(221,190,125,.48);border-radius:26px;background:radial-gradient(circle at 88% 18%,rgba(79,169,157,.27),transparent 32%),linear-gradient(135deg,#102a30 0%,#172b2b 42%,#191813 100%);box-shadow:0 16px 38px rgba(0,0,0,.28)}
    #coinWalletPage .cw-hero:after{content:"✦";position:absolute;right:22px;top:34px;font-size:68px;color:rgba(226,199,143,.22);text-shadow:0 0 26px rgba(111,211,194,.25);pointer-events:none}
    #coinWalletPage .cw-kicker{color:#d9bd83;font-size:10px;font-weight:850;letter-spacing:2.3px}
    #coinWalletPage h2{margin:8px 0;color:#fff0d0;font-size:27px}
    #coinWalletPage .cw-balance{font-size:42px;font-weight:900;letter-spacing:-1px;color:#e8ca8a;text-shadow:0 4px 18px rgba(232,202,138,.15)}
    #coinWalletPage .cw-tabs{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:8px;margin:18px 0}
    #coinWalletPage .cw-tabs button,#coinWalletPage .cw-button{border:1px solid rgba(213,184,125,.42);border-radius:14px;padding:12px 10px;background:linear-gradient(145deg,#182e30,#151817);color:#e8d4a7;font-weight:750;transition:transform .18s,border-color .18s,filter .18s}
    #coinWalletPage .cw-tabs button{font-size:12px;min-height:54px}
    #coinWalletPage .cw-tabs button.active,#coinWalletPage .cw-button.primary{background:linear-gradient(120deg,#f0d89d,#c69a52);border-color:#f0d89d;color:#1c211d;box-shadow:0 7px 18px rgba(198,154,82,.2)}
    #coinWalletPage .cw-button:active{transform:scale(.98)}
    #coinWalletPage .cw-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}
    #coinWalletPage .cw-card{position:relative;padding:17px;border:1px solid rgba(102,164,154,.28);border-radius:18px;background:linear-gradient(145deg,#172729,#151918 70%);box-shadow:0 8px 22px rgba(0,0,0,.16)}
    #coinWalletPage .cw-card h3{margin:0 0 7px;color:#f4e8d0}
    #coinWalletPage .cw-card .cw-button{margin-top:12px;width:100%}
    #coinWalletPage .cw-muted{color:#b9b9ae;font-size:12px;line-height:1.6}
    #coinWalletPage .cw-price{font-size:24px;font-weight:900;color:#e7c77f;margin:9px 0}
    #coinWalletPage .cw-panel>h3{color:#e8d3a3}
    #coinWalletPage label{display:block;margin:12px 0 5px;color:#d7c9aa;font-size:12px}
    #coinWalletPage input,#coinWalletPage select,#coinWalletPage textarea{width:100%;box-sizing:border-box;padding:12px;border:1px solid #52615a;border-radius:11px;background:#0c1718;color:#fff}
    #coinWalletPage .cw-panel{margin-top:16px}
    #coinWalletPage .cw-row{padding:12px 0;border-bottom:1px solid rgba(213,184,125,.18);display:flex;justify-content:space-between;gap:10px}
    #coinWalletPage .cw-status{min-height:24px;color:#e8ca8a;font-size:12px;padding:8px 2px}
    #coinWalletPage .cw-admin-card{padding:14px;margin:10px 0;border:1px solid #4b665d;border-radius:14px;background:#142323}
    #coinWalletPage .cw-actions{display:flex;gap:8px;flex-wrap:wrap;margin-top:10px}
    #coinWalletPage .cw-actions button{flex:1}
    #coinWalletPage .cw-account{padding:13px;border:1px dashed rgba(231,199,127,.5);border-radius:13px;background:rgba(8,20,21,.5);margin:12px 0}
    #coinWalletPage .cw-account strong{color:#f0d89d;letter-spacing:.4px}
    #coinWalletPage .cw-badge-state{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-top:10px;padding:10px;border:1px solid rgba(231,199,127,.3);border-radius:12px;background:rgba(7,15,15,.38);color:#e8d4a7;font-size:12px}
    #coinWalletPage .cw-package-featured{border-color:#d7b66f;box-shadow:0 0 0 1px rgba(215,182,111,.15),0 10px 25px rgba(0,0,0,.2)}
    #coinWalletPage .cw-package-tag{display:inline-block;padding:4px 8px;border-radius:99px;background:rgba(101,190,173,.16);color:#8cdbcb;font-size:10px;font-weight:800;margin-bottom:8px}
    @media(max-width:480px){#coinWalletPage .cw-grid{grid-template-columns:1fr}#coinWalletPage .cw-balance{font-size:36px}#coinWalletPage .cw-hero{padding:21px}#coinWalletPage .cw-tabs{gap:5px}#coinWalletPage .cw-tabs button{font-size:11px;padding:9px 5px}}
    body.light-theme #coinWalletPage{color:#2e281e;background:#f7f5ef}
    body.light-theme #coinWalletPage .cw-hero{background:linear-gradient(130deg,#e3f0eb,#fff7e7);color:#2e281e}
    body.light-theme #coinWalletPage .cw-hero h2{color:#263c39}
    body.light-theme #coinWalletPage .cw-card{background:#fff;border-color:#d8d1bf}
    body.light-theme #coinWalletPage .cw-card h3{color:#30291f}
    body.light-theme #coinWalletPage .cw-muted{color:#68665f}
    body.light-theme #coinWalletPage input,body.light-theme #coinWalletPage select,body.light-theme #coinWalletPage textarea{background:#fff;color:#241f18}
    body.light-theme #coinWalletPage .cw-account{background:#f5f1e7}
  `;;
  const walletThemeOverrides=document.createElement("style"); walletThemeOverrides.textContent="\n    #coinWalletPage{background:radial-gradient(ellipse at 50% 0%,rgba(211,177,112,.09),transparent 48%),#090909!important}\n    #coinWalletPage .cw-hero{isolation:isolate;background:radial-gradient(circle at 88% 18%,rgba(211,177,112,.16),transparent 34%),linear-gradient(135deg,#1b1b1b 0%,#111 62%,#1d1912 100%)!important;border-color:rgba(221,190,125,.58)!important;box-shadow:0 14px 34px rgba(0,0,0,.3),0 0 26px rgba(211,177,112,.08)!important}\n    #coinWalletPage .cw-hero:after{content:none!important}\n    #coinWalletPage .cw-tabs button,#coinWalletPage .cw-button{background:linear-gradient(145deg,#202020,#111)!important;border-color:rgba(213,184,125,.42)!important;color:#e8d4a7!important}\n    #coinWalletPage .cw-tabs button.active,#coinWalletPage .cw-button.primary{background:linear-gradient(120deg,#f0d89d,#c69a52)!important;color:#1c211d!important}\n    #coinWalletPage .cw-card{padding:13px!important;border-color:rgba(211,177,112,.28)!important;background:linear-gradient(145deg,#1b1b1b,#111 76%)!important}\n    #coinWalletPage .cw-price{margin:6px 0!important;font-size:22px!important}\n    #coinWalletPage .cw-package-tag{background:rgba(211,177,112,.16)!important;color:#f0d89d!important}\n    #coinWalletPage .cw-package-use{margin:5px 0 0;font-size:11px;line-height:1.4;color:#c8b994}\n    #coinWalletPage .cw-package-card{display:flex;flex-direction:column;min-height:230px}\n    #coinWalletPage .cw-package-tags{display:flex;flex-wrap:wrap;gap:5px;min-height:28px;align-content:flex-start}\n    #coinWalletPage .cw-package-tag{margin:0}\n    #coinWalletPage .cw-package-name{background:rgba(211,177,112,.18)!important;color:#f0d89d!important}\n    #coinWalletPage .cw-package-save{background:rgba(87,164,123,.16)!important;color:#91d8ad!important}\n    #coinWalletPage .cw-package-best{background:linear-gradient(120deg,#f0d89d,#c69a52)!important;color:#21180d!important}\n    #coinWalletPage .cw-package-card .cw-package-use{min-height:30px}\n    #coinWalletPage .cw-package-card .cw-button{margin-top:auto;min-height:44px}\n    #coinWalletPage .cw-request-status{display:inline-flex;align-items:center;border-radius:99px;padding:4px 8px;font-size:10px;font-weight:800;text-transform:capitalize;white-space:nowrap}\n    #coinWalletPage .cw-request-status.pending{background:rgba(211,177,112,.15);color:#e8ca8a}\n    #coinWalletPage .cw-request-status.approved{background:rgba(83,174,120,.16);color:#82d6a0}\n    #coinWalletPage .cw-request-status.rejected{background:rgba(211,104,104,.16);color:#f0a0a0}\n    @media(max-width:480px){#coinWalletPage .cw-grid{grid-template-columns:repeat(2,minmax(0,1fr))!important;gap:8px!important}#coinWalletPage .cw-card{padding:11px!important}}\n    body.light-theme #coinWalletPage{background:radial-gradient(ellipse at 50% 0%,rgba(195,154,82,.10),transparent 48%),#f8f4ea!important}\n    body.light-theme #coinWalletPage .cw-hero{background:radial-gradient(circle at 88% 18%,rgba(195,154,82,.14),transparent 35%),linear-gradient(135deg,#fffdf8,#f4eddf)!important;border-color:#d8bd83!important;box-shadow:0 12px 28px rgba(91,69,33,.08),0 0 20px rgba(195,154,82,.08)!important;color:#30291f!important}\n    body.light-theme #coinWalletPage .cw-hero h2{color:#30291f!important}\n    body.light-theme #coinWalletPage .cw-tabs button,body.light-theme #coinWalletPage .cw-button{background:#fffdf8!important;color:#65502e!important;border-color:#d8c49c!important}\n    body.light-theme #coinWalletPage .cw-tabs button.active,body.light-theme #coinWalletPage .cw-button.primary{background:linear-gradient(120deg,#f0d89d,#c69a52)!important;color:#1c211d!important}\n    body.light-theme #coinWalletPage .cw-card{background:#fff!important;border-color:#dfd3bb!important}\n    body.light-theme #coinWalletPage .cw-muted,body.light-theme #coinWalletPage .cw-package-use{color:#686257!important}\n    body.light-theme #coinWalletPage .cw-package-tag{background:#f4ead2!important;color:#765522!important}\n    body.light-theme #coinWalletPage .cw-request-status.pending{background:#f5ecd7;color:#795b25}\n    body.light-theme #coinWalletPage .cw-request-status.approved{background:#e7f3e9;color:#286b42}\n    body.light-theme #coinWalletPage .cw-request-status.rejected{background:#f8e8e8;color:#8a3434}\n"; document.head.appendChild(style);
  document.head.appendChild(walletThemeOverrides);
  const page = document.createElement("section");
  page.id = "coinWalletPage"; page.className = "panel hidden";
  page.innerHTML = `
    <div class="cw-shell">
      <div class="cw-hero"><div class="cw-kicker">THE MATCH · COIN WALLET</div><h2>Your Match Coins</h2><div class="cw-balance" id="cwBalance">— coins</div><p class="cw-muted">Buy coins by bank transfer. Coins are added only after an administrator verifies your transfer.</p></div>
      <div class="cw-tabs"><button class="active" data-cw-tab="buy">Buy coins</button><button data-cw-tab="history">Wallet history</button><button data-cw-tab="plus">Match Plus</button><button data-cw-tab="store">Match Store</button></div>
      <div id="cwBuy" class="cw-panel"><h3>Choose a coin package</h3><div class="cw-grid" id="cwPackages"></div>
        <div class="cw-card cw-panel" id="cwTransfer" hidden><h3 id="cwSelectedPackage">Bank transfer</h3><p class="cw-muted">Transfer the exact amount shown below. After paying, submit the sender name and transfer reference exactly as shown on your receipt. Keep your receipt until review is complete. Verification is manual and timing can vary; Wallet history will show Pending until the request is Approved or Rejected.</p>
          <div class="cw-account"><div class="cw-row"><span>Network</span><strong>MTN MoMo</strong></div><div class="cw-row"><span>Account name</span><strong>JUSTICE TRUST UGOALA</strong></div><div class="cw-row"><span>Account number</span><strong id="cwAccountNumber">0896939533</strong></div><button type="button" class="cw-button" id="cwCopyAccount">Copy account number</button></div><p class="cw-muted" id="cwPaymentAmount"></p>
          <form id="cwPurchaseForm"><label for="cwSender">Sender name</label><input id="cwSender" maxlength="120" required autocomplete="name"><label for="cwReference">Transfer reference</label><input id="cwReference" maxlength="160" required><button class="cw-button primary" style="width:100%;margin-top:14px">Submit transfer for review</button></form>
        </div>
      </div>
      <div id="cwHistory" class="cw-panel" hidden><h3>Wallet activity</h3><div id="cwLedger" class="cw-card">Loading wallet history…</div><h3 style="margin-top:20px">Coin transfer requests</h3><div id="cwRequests" class="cw-card">Loading requests…</div></div>
      <div id="cwPlus" class="cw-panel" hidden><h3>Match Plus memberships</h3><p class="cw-muted">Spend coins from your wallet. Membership benefits activate only through the Match Plus entitlement system.</p><div class="cw-grid">
        <article class="cw-card"><h3>Match Plus</h3><div class="cw-price">300 coins</div><p class="cw-muted">30 days · Access Premium Nearby, up to 3 Rewinds per day and up to 3 Stories per Lagos calendar day.</p><button class="cw-button primary" data-cw-tier="plus">Activate with 300 coins</button></article>
        <article class="cw-card"><h3>Match Quarterly</h3><div class="cw-price">800 coins</div><p class="cw-muted">90 days · Match Plus benefits, unlimited Likes, incoming likes, advanced filters, Premium messaging and included Super Likes, unlimited Stories, up to 10 Rewinds per day and one Profile Boost every 7 days.</p><button class="cw-button primary" data-cw-tier="quarterly">Activate with 800 coins</button></article>
        <article class="cw-card"><h3>Match Annual</h3><div class="cw-price">2,800 coins</div><p class="cw-muted">365 days · All Premium benefits, including Premium messaging and included Super Likes, unlimited Rewinds and one Profile Boost every 24 hours. Includes a 50-coin reward every 30 days while active, granted by an administrator.</p><button class="cw-button primary" data-cw-tier="annual">Activate with 2,800 coins</button></article>
      </div></div>
      <div id="cwStore" class="cw-panel" hidden><h3>Individual Match Store</h3><p class="cw-muted">Choose an item to buy it separately. Confirm each purchase before coins are deducted. Your purchased quantity is shown in your inventory below each item.</p><div class="cw-grid" id="cwStoreItems"></div></div>
      <p id="cwStatus" class="cw-status" role="status" aria-live="polite"></p><button id="cwBack" class="cw-button">← Back</button>
    </div>`;
  document.body.appendChild(page);
  const nav = document.querySelector('#bottomNavigation');
  if (nav && !nav.querySelector('[data-page="coinWalletPage"]')) {
    const button = document.createElement("button"); button.type="button";button.dataset.page="coinWalletPage";button.setAttribute("aria-label","Coin Wallet");button.innerHTML='<span class="nav-icon" aria-hidden="true">◈</span><span>Coins</span>';nav.insertBefore(button,nav.lastElementChild);
  }
  let selected = null;
  const status = message => { document.getElementById("cwStatus").textContent = message || ""; };
  const setTab = name => {
    ["buy","history","plus","store"].forEach(k=>{document.getElementById("cw"+k[0].toUpperCase()+k.slice(1)).hidden=k!==name;});
    page.querySelectorAll("[data-cw-tab]").forEach(b=>b.classList.toggle("active",b.dataset.cwTab===name));
  };
  window.openCoinMemberships = async tier => {
    if(typeof window.show==="function")window.show("coinWalletPage");
    setTab("plus");
    try{await refresh();status("");}catch(error){status(error.message||"Wallet unavailable.");}
    if(tier){
      const button=page.querySelector('[data-cw-tier="'+tier+'"]');
      button?.scrollIntoView({behavior:"smooth",block:"center"});
    }
  };
  const getUser = async () => { const {data,error}=await client.auth.getUser();if(error)throw error;if(!data.user)throw new Error("Please sign in to use your coin wallet.");return data.user; };
  async function refresh(){
    const user=await getUser();
    const {data:wallet,error}=await client.from("coin_wallets").select("balance").eq("user_id",user.id).maybeSingle();
    if(error)throw error;
    document.getElementById("cwBalance").textContent=(wallet?.balance||0).toLocaleString("en-NG")+" coins";
    const [ledger,requests,inventory]=await Promise.all([
      client.from("coin_ledger").select("amount,entry_type,description,created_at,balance_after").eq("user_id",user.id).order("created_at",{ascending:false}).limit(40),
      client.from("coin_purchase_requests").select("id,coins,amount_ngn,status,admin_note,transfer_reference,created_at").eq("user_id",user.id).order("created_at",{ascending:false}).limit(20),
      client.from("coin_store_inventory").select("item_code,quantity").eq("user_id",user.id)
    ]);
    if(ledger.error)throw ledger.error;if(requests.error)throw requests.error;if(inventory.error)throw inventory.error;
    // Badge activation is an optional enhancement. If its production migration has
    // not been applied yet, keep the wallet and individual store usable.
    let badgeIsActive=false;
    const activeBadge=await client.rpc("get_active_profile_badge_ids",{p_user_ids:[user.id]});
    if(!activeBadge.error) badgeIsActive=(activeBadge.data||[]).some(row=>row.user_id===user.id);
    else console.warn("Profile badge status is unavailable; coin store remains usable.",activeBadge.error);
    let activeEffect = null;
    const activeEffects = await client.rpc("get_active_profile_effects",{p_user_ids:[user.id]});
    if(!activeEffects.error) activeEffect=(activeEffects.data||[]).find(row=>row.user_id===user.id)?.effect_code||null;
    else console.warn("Profile effect status is unavailable.",activeEffects.error);
    renderStore(inventory.data||[],badgeIsActive,activeEffect);
    document.getElementById("cwLedger").innerHTML=ledger.data?.length?ledger.data.map(x=>'<div class="cw-row"><span><strong>'+esc(x.description)+'</strong><br><small class="cw-muted">'+esc(new Date(x.created_at).toLocaleString())+'</small></span><strong style="color:'+(x.amount>0?'#62c78c':'#d58c8c')+'">'+(x.amount>0?'+':'')+x.amount+' coins</strong></div>').join(""):'No wallet transactions yet.';
    document.getElementById("cwRequests").innerHTML=requests.data?.length?requests.data.map(x=>'<div class="cw-row"><span>'+x.coins+' coins · '+money(x.amount_ngn)+'<br><small class="cw-muted">Payment reference: '+esc(x.transfer_reference||"Not available")+'</small><br><small class="cw-muted">Request code: '+esc(String(x.id||"").slice(0,8).toUpperCase())+' · '+esc(x.admin_note||("Submitted "+new Date(x.created_at).toLocaleString()))+'</small></span><strong class="cw-request-status '+esc(String(x.status||"pending").toLowerCase())+'">'+esc(x.status||"Pending")+'</strong></div>').join(""):'No coin purchase requests yet.'
  }
  window.addEventListener("match:wallet-updated", event => {
    if (!page.isConnected) return;
    refresh().catch(error => console.warn("Coin wallet refresh after referral reward failed:", error));
  });
  function renderStore(rows,badgeIsActive,activeEffect){
    const owned=new Map(rows.map(row=>[row.item_code,Number(row.quantity||0)]));
    document.getElementById("cwStoreItems").innerHTML=STORE_ITEMS.map(item=>{
      const count=(owned.get(item.code)||0)*item.quantity;
      const badgeControl=item.code==="decorative_badge"&&count>0
        ? '<div class="cw-badge-state"><span>'+(badgeIsActive?'✦ Badge is active on your profile':'Badge is not active')+'</span><button type="button" class="cw-button '+(badgeIsActive?'':'primary')+'" data-cw-badge-toggle="'+(badgeIsActive?'off':'on')+'">'+(badgeIsActive?'Deactivate':'Activate badge')+'</button></div>'
        : '';
      const boostControl=(item.code==="profile_boost_24h"||item.code==="profile_boost_3")&&count>0
        ? '<div class="cw-badge-state"><span>Ready to use</span><button type="button" class="cw-button primary" data-cw-boost-activate="'+item.code+'">'+(item.code==="profile_boost_3"?'Use 3-boost pack':'Activate 24-hour boost')+'</button></div>'
        : '';
      const priorityControl=(item.code==="priority_7d"||item.code==="priority_30d")&&count>0
        ? '<div class="cw-badge-state"><span>Ready to activate</span><button type="button" class="cw-button primary" data-cw-priority-activate="'+item.code+'">Activate '+(item.code==="priority_7d"?"7-day":"30-day")+' visibility</button></div>'
        : '';
      const effectControl=item.code==="animated_effect"&&count>0
        ? '<div class="cw-badge-state" style="display:block"><label for="cwProfileEffect">Choose your profile effect</label><select id="cwProfileEffect" class="cw-effect-select"><option value="sparkle" '+(activeEffect==="sparkle"?"selected":"")+'>✨ Sparkle</option><option value="glow" '+(activeEffect==="glow"?"selected":"")+'>✧ Soft glow</option><option value="hearts" '+(activeEffect==="hearts"?"selected":"")+'>♡ Floating hearts</option><option value="shimmer" '+(activeEffect==="shimmer"?"selected":"")+'>✦ Shimmer</option></select><button type="button" class="cw-button primary" data-cw-effect-toggle="'+(activeEffect?"off":"on")+'">'+(activeEffect?"Deactivate effect":"Activate effect")+'</button><p class="cw-muted">'+(activeEffect?"Your selected effect is active on supported Discover and profile views.":"Permanent unlock · Choose any style and change it whenever you like.")+'</p></div>'
        : '';
      const purchaseControl=item.code==="animated_effect"&&count>0
        ? '<button class="cw-button" type="button" disabled>Permanent unlock owned</button>'
        : '<button class="cw-button primary" data-cw-store-item="'+item.code+'">Buy '+item.name+'</button>';
      return '<article class="cw-card"><h3>'+item.name+'</h3><div class="cw-price">'+item.cost+' coins</div><p class="cw-muted">In your inventory: <strong>'+count+'</strong></p>'+purchaseControl+badgeControl+boostControl+priorityControl+effectControl+'</article>';
    }).join("");
  }
  const packageMath = window.MatchCoinPackageMath;
  const parsePrice = value => {
    const digits = String(value ?? "").replace(/[^0-9.]/g, "");
    const amount = Number(digits);
    return Number.isFinite(amount) && amount > 0 ? amount : null;
  };
  const starterCoins = packageMath?.parseCoinAmount(PACKS[0]?.[2]);
  const starterPrice = parsePrice(PACKS[0]?.[3]);
  document.getElementById("cwPackages").innerHTML=PACKS.map((p,i)=>{
    const usage = packageMath?.calculatePackageUse(p?.[2]);
    const price = parsePrice(p?.[3]);
    const savings = i > 0 && usage && starterCoins && starterPrice && price
      ? Math.max(0, Math.round((1 - (price / usage.coins) / (starterPrice / starterCoins)) * 100))
      : null;
    const tags = [
      savings !== null && savings > 0 ? '<span class="cw-package-tag cw-package-save">Save '+savings+'%</span>' : '',
      i === PACKS.length - 1 ? '<span class="cw-package-tag cw-package-best">Best value</span>' : ''
    ].filter(Boolean).join("");
    const useLine = usage
      ? '<p class="cw-package-use">Use for: '+usage.superLikes.toLocaleString("en-NG")+' Super Likes or '+usage.boosts.toLocaleString("en-NG")+' 24-hour boosts</p>'
      : '';
    return '<article class="cw-card cw-package-card '+(i===1?'cw-package-featured':'')+'><div class="cw-package-tags">'+tags+'</div><h3>'+esc(p?.[1] || "Coin package")+'</h3><div class="cw-price">'+esc(p?.[2] || "")+'</div><strong>'+esc(p?.[3] || "")+'</strong>'+useLine+'<button class="cw-button primary" data-cw-package="'+esc(p?.[0] || "")+'">Choose</button></article>';
  }).join("");
  page.addEventListener("click",async event=>{
    const badgeToggle=event.target.closest("[data-cw-badge-toggle]");
    if(badgeToggle){
      badgeToggle.disabled=true;
      const activate=badgeToggle.dataset.cwBadgeToggle==="on";
      try{
        const {error}=await client.rpc("set_my_profile_badge_active",{p_active:activate});
        if(error)throw error;
        await refresh();
        status(activate?"Your Special Profile Badge is now active and visible on your profile, Discover and member profile views.":"Your Special Profile Badge has been deactivated.");
      }catch(error){status(error.message||"Could not update your profile badge.");badgeToggle.disabled=false;}
      return;
    }
    const effectToggle=event.target.closest("[data-cw-effect-toggle]");
    if(effectToggle){
      const select=document.getElementById("cwProfileEffect");
      const effectCode=select?.value||"sparkle";
      const activate=effectToggle.dataset.cwEffectToggle==="on";
      effectToggle.disabled=true;
      try{
        const {error}=await client.rpc("set_my_profile_effect",{p_effect_code:effectCode,p_active:activate});
        if(error)throw error;
        await refresh();
        profileEffectCache.clear();
        scheduleProfileEffectScan();
        status(activate?"Your animated profile effect is active. It will appear on your Discover card and full profile wherever profile effects are supported.":"Your animated profile effect has been deactivated.");
      }catch(e){status(e.message||"Could not update your profile effect.");effectToggle.disabled=false;}
      return;
    }
    const boostButton=event.target.closest("[data-cw-boost-activate]");
    if(boostButton){
      const itemCode=boostButton.dataset.cwBoostActivate;
      boostButton.disabled=true;
      let confirmed=false;
      try{
        confirmed=await window.matchConfirm(
          itemCode==="profile_boost_3"
            ? "Use one 3-boost pack? One 24-hour boost starts now and the other two will remain in your inventory."
            : "Activate your purchased 24-hour Profile Boost now?",
          "Activate Profile Boost"
        );
      }catch(e){status(e.message||"Could not open boost confirmation.");}
      if(!confirmed){boostButton.disabled=false;return;}
      try{
        const {data,error}=await client.rpc("activate_my_purchased_profile_boost",{p_item_code:itemCode});
        if(error)throw error;
        await refresh();
        const end=data?.ends_at?new Date(data.ends_at):new Date(Date.now()+24*60*60*1000);
        status("Your purchased Profile Boost is active until "+end.toLocaleString()+". No membership cooldown or extra coin charge was applied.");
      }catch(e){status(e.message||"Could not activate your purchased Profile Boost.");boostButton.disabled=false;}
      return;
    }
    const priorityButton=event.target.closest("[data-cw-priority-activate]");
    if(priorityButton){
      const itemCode=priorityButton.dataset.cwPriorityActivate;
      priorityButton.disabled=true;
      let confirmed=false;
      try{
        const duration=itemCode==="priority_30d"?"30 days":"7 days";
        confirmed=await window.matchConfirm(
          "Activate your purchased "+duration+" Priority Visibility now? The remaining duration will extend if you already have active Priority Visibility.",
          "Activate Priority Visibility"
        );
      }catch(e){status(e.message||"Could not open Priority Visibility confirmation.");}
      if(!confirmed){priorityButton.disabled=false;return;}
      try{
        const {data,error}=await client.rpc("activate_my_priority_visibility",{p_item_code:itemCode});
        if(error)throw error;
        await refresh();
        const end=data?.expires_at?new Date(data.expires_at):null;
        status("Priority Visibility is active"+(end?" until "+end.toLocaleString():"")+".");
      }catch(e){status(e.message||"Could not activate Priority Visibility.");priorityButton.disabled=false;}
      return;
    }
    const packageButton=event.target.closest("[data-cw-package]");
    if(packageButton){selected=PACKS.find(p=>p[0]===packageButton.dataset.cwPackage);document.getElementById("cwSelectedPackage").textContent=selected[2]+" · "+selected[3];document.getElementById("cwPaymentAmount").textContent="Please transfer exactly "+selected[3]+" for "+selected[2]+".";document.getElementById("cwTransfer").hidden=false;status("Transfer the exact amount, then submit your sender name and reference.");document.getElementById("cwTransfer").scrollIntoView({behavior:"smooth",block:"center"});}
    const storeButton=event.target.closest("[data-cw-store-item]");
    if(storeButton){
      const item=STORE_ITEMS.find(entry=>entry.code===storeButton.dataset.cwStoreItem);
      if(!item)return;
      storeButton.disabled=true;
      let confirmed=false;
      try{
        confirmed=await window.matchConfirm(
          "Buy "+item.name+" for "+item.cost+" coins? The item will be added to your account inventory.",
          "Confirm purchase"
        );
      }catch(e){status(e.message||"Could not open purchase confirmation.");}
      if(!confirmed){storeButton.disabled=false;return;}
      let requestKeyStorage=null;
      try{
        const user=await getUser();
        requestKeyStorage="theMatch.coinStoreRequest."+user.id+"."+item.code;
        let requestKey;
        try{
          requestKey=window.localStorage.getItem(requestKeyStorage);
          if(!requestKey){
            requestKey="store:"+item.code+":"+crypto.randomUUID();
            window.localStorage.setItem(requestKeyStorage,requestKey);
          }
        }catch(storageError){
          requestKey=storeButton.dataset.pendingRequestKey||(storeButton.dataset.pendingRequestKey="store:"+item.code+":"+crypto.randomUUID());
        }
        status("Purchasing "+item.name+"…");
        const {data,error}=await client.rpc("coin_buy_store_item",{p_item_code:item.code,p_idempotency_key:requestKey});
        if(error)throw error;
        await refresh();
        try{if(requestKeyStorage)window.localStorage.removeItem(requestKeyStorage);}catch(storageError){}
        delete storeButton.dataset.pendingRequestKey;
        status(item.name+" purchased successfully and added to your inventory. Wallet balance: "+Number(data||0).toLocaleString("en-NG")+" coins.");
      }catch(e){
        status((e.message||"Purchase could not be completed.")+" If the request may have completed, retry; the same purchase reference will be reused.");
      }finally{storeButton.disabled=false;}
    }
    const tierButton=event.target.closest("[data-cw-tier]");
    if(tierButton){
      const tier=tierButton.dataset.cwTier;
      const labels={plus:"Match Plus",quarterly:"Match Quarterly",annual:"Match Annual"};
      const costs={plus:300,quarterly:800,annual:2800};
      tierButton.disabled=true;
      let confirmed=false;
      try{confirmed=await window.matchConfirm("This will deduct "+costs[tier].toLocaleString("en-NG")+" coins from your wallet and activate "+labels[tier]+". Continue?","Activate "+labels[tier]);}
      catch(e){status(e.message||"Could not open confirmation.");}
      if(!confirmed){tierButton.disabled=false;return;}
      status("Activating "+labels[tier]+"…");
      let requestKeyStorage=null;
      try{
        const user=await getUser();
        requestKeyStorage="theMatch.coinMembershipRequest."+user.id+"."+tier;
        let requestKey;
        try{
          requestKey=window.localStorage.getItem(requestKeyStorage);
          if(!requestKey){
            requestKey="membership:"+tier+":"+crypto.randomUUID();
            window.localStorage.setItem(requestKeyStorage,requestKey);
          }
        }catch(storageError){
          requestKey=tierButton.dataset.pendingRequestKey||(tierButton.dataset.pendingRequestKey="membership:"+tier+":"+crypto.randomUUID());
        }
        const {data,error}=await client.rpc("coin_buy_membership",{p_tier:tier,p_idempotency_key:requestKey});
        if(error)throw error;
        await refresh();
        try{if(requestKeyStorage)window.localStorage.removeItem(requestKeyStorage);}catch(storageError){}
        delete tierButton.dataset.pendingRequestKey;
        status(labels[tier]+" activated successfully. Your wallet balance is "+Number(data||0).toLocaleString("en-NG")+" coins.");
      }catch(e){status((e.message||"Could not activate membership.")+" If the request may have completed, retry using the same button; the request reference will be reused.");}
      finally{tierButton.disabled=false;}
    }
    const tab=event.target.closest("[data-cw-tab]");if(tab){setTab(tab.dataset.cwTab);if(tab.dataset.cwTab==="history")refresh().catch(e=>status(e.message));}
  });
  document.getElementById("cwPurchaseForm").addEventListener("submit",async event=>{
    event.preventDefault();const button=event.submitter;button.disabled=true;status("Submitting your transfer for admin review…");
    try{await getUser();const {data,error}=await client.rpc("coin_submit_purchase",{p_package_code:selected?.[0],p_sender_name:document.getElementById("cwSender").value.trim(),p_transfer_reference:document.getElementById("cwReference").value.trim()});if(error)throw error;document.getElementById("cwPurchaseForm").reset();document.getElementById("cwTransfer").hidden=true;selected=null;status("Your request has been submitted. Coins will appear after an administrator verifies your transfer.");await refresh();}
    catch(e){status(e.message||"Could not submit your request.");}finally{button.disabled=false;}
  });
  const adminSection=document.createElement("section");adminSection.className="admin-feature-section";adminSection.innerHTML='<div class="admin-section-heading admin-queue-heading"><div><p class="admin-eyebrow">COIN WALLET</p><h3>Coin transfer requests</h3></div><button type="button" id="cwAdminRefresh" class="admin-refresh-button">↻ Refresh</button></div><div class="admin-tool-row"><label for="cwAdminFilter">Show</label><select id="cwAdminFilter" aria-label="Filter coin payments"><option value="pending">Pending approval</option><option value="all">All payments</option><option value="approved">Approved</option><option value="rejected">Rejected</option></select></div><div id="cwAdminQueue" class="admin-queue-list">Open the admin dashboard to load requests.</div>';
  const adminShell=document.querySelector("#adminPanel .admin-shell");
  const adminWelcome=adminShell?.querySelector(".admin-welcome-strip");
  if(adminWelcome) adminWelcome.insertAdjacentElement("afterend",adminSection);
  else adminShell?.prepend(adminSection);
  async function loadAdminQueue(){
    const target=document.getElementById("cwAdminQueue");if(!target)return;target.textContent="Checking administrator access…";
    try{const {data:ok,error:authError}=await client.rpc("coin_is_admin");if(authError||ok!==true)throw new Error("Administrator access required.");
      const filter=document.getElementById("cwAdminFilter")?.value||"pending";let query=client.from("coin_purchase_requests").select("id,user_id,package_code,coins,amount_ngn,sender_name,transfer_reference,created_at,status").order("created_at",{ascending:false}).limit(200);if(filter!=="all")query=query.eq("status",filter);const {data,error}=await query;
      if(error)throw error;if(!data?.length){target.textContent="No coin transfers for this filter.";return;}
      target.replaceChildren();
      data.forEach(request=>{const card=document.createElement("article");card.className="cw-admin-card";const title=document.createElement("strong");title.textContent=request.coins+" coins · "+money(request.amount_ngn)+" · "+request.status.toUpperCase();const detail=document.createElement("p");detail.className="cw-muted";detail.textContent="Sender: "+request.sender_name+" · Member ID: "+request.user_id+" · Ref: "+request.transfer_reference+" · "+new Date(request.created_at).toLocaleString();const actions=document.createElement("div");actions.className="cw-actions";const approve=document.createElement("button");approve.className="cw-button primary";approve.textContent="Approve & credit";const reject=document.createElement("button");reject.className="cw-button";reject.textContent="Reject";approve.onclick=()=>review(request.id,"approved",null,approve);reject.onclick=()=>{const reason=window.prompt("Enter the reason for rejecting this transfer:");if(reason)review(request.id,"rejected",reason,reject);};if(request.status==="pending")actions.append(approve,reject);card.append(title,detail,actions);target.append(card);});
    }catch(e){target.textContent=e.message||"Could not load coin requests.";}
  }
  async function review(id,decision,reason,button){button.disabled=true;try{const {error}=await client.rpc("coin_admin_review_purchase",{p_request_id:id,p_decision:decision,p_reason:reason});if(error)throw error;await loadAdminQueue();}catch(e){alert(e.message||"Review failed.");button.disabled=false;}}
  document.getElementById("cwAdminRefresh")?.addEventListener("click",loadAdminQueue);document.getElementById("cwAdminFilter")?.addEventListener("change",loadAdminQueue);
  document.getElementById("cwCopyAccount")?.addEventListener("click",async()=>{try{await navigator.clipboard.writeText("0896939533");status("Account number copied.");}catch(e){status("Please copy the account number manually.");}});
  document.addEventListener("click",async event=>{
    const navButton=event.target.closest('#bottomNavigation [data-page="coinWalletPage"]');if(!navButton)return;
    event.preventDefault();event.stopImmediatePropagation();
    if(typeof window.show==="function")window.show("coinWalletPage");
    try{await refresh();status("");}catch(e){status(e.message||"Wallet unavailable.");}
  },true);
  document.getElementById("cwBack").addEventListener("click",()=>{if(typeof window.show==="function")window.show("discover");});
  document.getElementById("openAdminDashboardBtn")?.addEventListener("click",()=>setTimeout(loadAdminQueue,500));
  document.getElementById("adminRefreshBtn")?.addEventListener("click",()=>setTimeout(loadAdminQueue,500));
  document.getElementById("adminOpenCoinWalletBtn")?.addEventListener("click",loadAdminQueue);

  document.getElementById("adminPanel")?.addEventListener("transitionend",loadAdminQueue);
  window.addEventListener("match:admin-opened",loadAdminQueue);
  page.querySelector('[data-cw-tab="plus"]')?.addEventListener("click",()=>setTab("plus"));
  page.querySelector('[data-cw-tab="store"]')?.addEventListener("click",()=>setTab("store"));
  document.getElementById("adminPanel")?.querySelector(".admin-shell")?.addEventListener("click",event=>{if(event.target.closest("#adminRefreshBtn"))loadAdminQueue();});

  // Display active effects on profile surfaces carrying the member ID. This observer
  // is deliberately isolated from authentication and the existing profile renderers.
  const profileEffectStyle=document.createElement("style");
  profileEffectStyle.textContent=`
    .tm-profile-effect-host{position:relative!important;isolation:isolate}
    .tm-profile-effect-host:after{content:"";position:absolute;inset:-4px;border:2px solid transparent;border-radius:inherit;pointer-events:none;z-index:5}
    .tm-profile-effect-host[data-match-profile-effect="sparkle"]:after{border-color:#e7c77f;box-shadow:0 0 10px rgba(231,199,127,.8),inset 0 0 8px rgba(231,199,127,.2);animation:tmEffectPulse 2.4s ease-in-out infinite}
    .tm-profile-effect-host[data-match-profile-effect="glow"]:after{border-color:#a9e5d7;box-shadow:0 0 18px 4px rgba(120,220,196,.55);animation:tmEffectGlow 2.8s ease-in-out infinite}
    .tm-profile-effect-host[data-match-profile-effect="hearts"]:before{content:"♡  ♥  ♡";position:absolute;top:-15px;right:2px;color:#ed9bb5;font-size:17px;letter-spacing:5px;text-shadow:0 1px 8px rgba(237,155,181,.8);pointer-events:none;z-index:6;animation:tmEffectFloat 3s ease-in-out infinite}
    .tm-profile-effect-host[data-match-profile-effect="shimmer"]:after{border-color:rgba(255,255,255,.75);background:linear-gradient(110deg,transparent 15%,rgba(255,255,255,.28) 45%,transparent 70%);background-size:220% 100%;animation:tmEffectShimmer 2.6s linear infinite}
    @keyframes tmEffectPulse{50%{filter:brightness(1.35);transform:scale(1.012)}}
    @keyframes tmEffectGlow{50%{box-shadow:0 0 24px 7px rgba(120,220,196,.72)}}
    @keyframes tmEffectFloat{50%{transform:translateY(-5px)}}
    @keyframes tmEffectShimmer{to{background-position:-220% 0}}
    @media(prefers-reduced-motion:reduce){.tm-profile-effect-host:before,.tm-profile-effect-host:after{animation:none!important}}
  `;
  document.head.appendChild(profileEffectStyle);
  const profileEffectCache=new Map();
  let profileEffectScanQueued=false;
  async function scanMatchProfileEffects(){
    profileEffectScanQueued=false;
    const nodes=[...document.querySelectorAll("[data-user-id],[data-profile-id],[data-member-id]")];
    const byId=new Map();
    for(const node of nodes){
      const id=node.dataset.userId||node.dataset.profileId||node.dataset.memberId;
      if(!id||! /^[0-9a-f-]{36}$/i.test(id))continue;
      const host=node.matches(".photo-item,.tm-profile-photo-frame")
        ? node
        : (node.closest("[data-profile-card],[data-discover-card],.profile-card,.discover-card,.profile-details,.profile-modal,.profile-view,article")||node);
      if(!byId.has(id))byId.set(id,new Set());
      byId.get(id).add(host);
    }
    const missing=[...byId.keys()].filter(id=>!profileEffectCache.has(id));
    for(let i=0;i<missing.length;i+=100){
      const batch=missing.slice(i,i+100);
      try{
        const {data,error}=await client.rpc("get_active_profile_effects",{p_user_ids:batch});
        if(error)throw error;
        batch.forEach(id=>profileEffectCache.set(id,null));
        (data||[]).forEach(row=>profileEffectCache.set(row.user_id,row.effect_code));
      }catch(error){console.warn("Could not load profile effects for visible members.",error);return;}
    }
    byId.forEach((hosts,id)=>{
      const effect=profileEffectCache.get(id);
      hosts.forEach(host=>{
        if(effect){
          const image=host.matches("img")?host:host.querySelector("img");
          const visualHost=image?.parentElement||host;
          visualHost.classList.add("tm-profile-effect-host");
          if(visualHost.dataset.matchProfileEffect!==effect)visualHost.dataset.matchProfileEffect=effect;
        }else{
          if(host.classList?.contains("tm-profile-effect-host")){host.classList.remove("tm-profile-effect-host");delete host.dataset.matchProfileEffect;}
          host.querySelectorAll(".tm-profile-effect-host").forEach(el=>{el.classList.remove("tm-profile-effect-host");delete el.dataset.matchProfileEffect;});
        }
      });
    });
  }
  function scheduleProfileEffectScan(){
    if(profileEffectScanQueued)return;
    profileEffectScanQueued=true;
    window.setTimeout(scanMatchProfileEffects,120);
  }
  if(document.body){
    new MutationObserver(scheduleProfileEffectScan).observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:["data-user-id","data-profile-id","data-member-id"]});
    scheduleProfileEffectScan();
    document.addEventListener("match:profile-rendered",scheduleProfileEffectScan);
    document.addEventListener("match:profile-opened",scheduleProfileEffectScan);
  }
})();
