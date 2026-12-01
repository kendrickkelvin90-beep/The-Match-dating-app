/* Focused Edit Profile lifestyle presentation. Does not alter authentication, chat, payments or admin. */
(function () {
  "use strict";
  const $ = (id) => document.getElementById(id);
  const interestGroups = {
    "Sports": ["Football","Basketball","Fitness","Gym","Running","Swimming","Cycling","Yoga","Volleyball","Tennis","Badminton","Boxing & martial arts"],
    "Entertainment": ["Music","Movies & TV","Gaming","Art & design","Photography","Dancing","Nightlife","Comedy","Podcasts","Board games","Live events","Concerts & festivals","Anime & manga","Writing & poetry"],
    "Lifestyle": ["Travel","Food & cooking","Reading","Fashion","Nature & hiking","Pets","Beach & outdoors","Gardening","Cooking & baking","Street food","Cafés","Camping","Road trips","Fashion & beauty","Home decor","DIY & crafts","History & museums"],
    "Social": ["Volunteering","Technology","Business","Spirituality","Cars","Languages","Startups & entrepreneurship"]
  };
  const preferenceIds = {
    smoking:"partnerSmoking", drinking:"partnerDrinking", activity_level:"partnerActivity",
    pets:"partnerPets", children:"partnerChildren", relationship_intention:"partnerIntention"
  };
  const modes = Object.fromEntries(Object.keys(preferenceIds).map(key => [key,"preference"]));

  function makeAccordion(card, heading, open) {
    if (!card || card.querySelector(":scope > details.tm-profile-accordion")) return;
    const details=document.createElement("details");
    details.className="tm-profile-accordion";
    if(open) details.open=true;
    const summary=document.createElement("summary");
    summary.textContent=heading;
    details.appendChild(summary);
    const body=document.createElement("div");
    body.className="tm-accordion-body";
    Array.from(card.children).forEach(child=>{
      if(child.tagName==="H2" || (child.tagName==="STRONG" && child.textContent.trim()===heading)) child.remove();
      else body.appendChild(child);
    });
    details.appendChild(body);
    card.appendChild(details);
  }

  function buildInterestChips() {
    const grid=document.querySelector(".dating-interest-grid");
    if(!grid || grid.dataset.tmGrouped==="true") return;
    grid.dataset.tmGrouped="true";
    const inputs=Array.from(grid.querySelectorAll('input[name="datingInterest"]'));
    const byValue=new Map(inputs.map(input=>[input.value,input.closest("label")]));
    grid.replaceChildren();
    Object.entries(interestGroups).forEach(([heading, values])=>{
      const group=document.createElement("section");
      group.className="tm-interest-group";
      const title=document.createElement("h4"); title.textContent=heading; group.appendChild(title);
      values.forEach(value=>{
        const label=byValue.get(value);
        if(!label) return;
        label.classList.add("tm-interest-chip");
        group.appendChild(label);
      });
      grid.appendChild(group);
    });
    const counter=$("datingInterestCount");
    if(counter) counter.classList.add("tm-sticky-interest-count");
  }

  function buildIdentityField() {
    const flag=$("lgbtqLifestyleFlag");
    const identity=document.querySelector('[data-profile-step="1"] .profile-step-heading');
    if(!flag || flag.dataset.tmMoved==="true" || !identity) return;
    const roleCard=$("queerRolePreferencesSection");
    const card=document.createElement("div");
    card.className="member-card tm-identity-lifestyle";
    card.innerHTML='<h3>Identity (optional)</h3><p class="small">Choose whether this optional lifestyle detail appears on your profile.</p>';
    const valueLabel=document.createElement("label");
    valueLabel.className="tm-toggle-row";
    valueLabel.append(flag,document.createTextNode(" LGBTQ+ lifestyle"));
    const share=document.createElement("input");
    share.type="checkbox"; share.id="shareLgbtqLifestyle";
    share.checked=window.tmSavedShareLgbtqLifestyle===true;
    share.setAttribute("aria-label","Show LGBTQ+ lifestyle on my profile");
    const shareLabel=document.createElement("label");
    shareLabel.className="tm-toggle-row";
    shareLabel.append(share,document.createTextNode(" Show on my profile"));
    card.append(valueLabel,shareLabel);
    (roleCard?.parentElement || identity.parentElement).insertBefore(card,roleCard || identity.nextElementSibling);
    flag.dataset.tmMoved="true";
  }

  function buildPreferenceModes() {
    const card=$("datingPartnerPreferences");
    if(!card || card.dataset.tmModesBuilt==="true") return;
    card.dataset.tmModesBuilt="true";
    Object.entries(preferenceIds).forEach(([key,id])=>{
      const select=$(id);
      const label=card.querySelector('label[for="'+id+'"]');
      if(!select || !label) return;
      const row=document.createElement("div"); row.className="tm-preference-row";
      label.parentNode.insertBefore(row,label);
      row.append(label,select);
      const control=document.createElement("div"); control.className="tm-mode-control";
      control.setAttribute("role","group"); control.setAttribute("aria-label",label.textContent+" mode");
      ["preference","dealbreaker"].forEach(mode=>{
        const button=document.createElement("button");
        button.type="button"; button.dataset.mode=mode;
        button.textContent=mode==="preference"?"Preference":"Deal-breaker";
        button.setAttribute("aria-pressed",mode==="preference"?"true":"false");
        button.addEventListener("click",()=>{
          modes[key]=mode;
          control.querySelectorAll("button").forEach(b=>b.setAttribute("aria-pressed",String(b===button)));
        });
        control.appendChild(button);
      });
      row.appendChild(control);
    });
    const note=document.createElement("p");
    note.className="small tm-dealbreaker-note";
    note.textContent="Deal-breakers may hide many people.";
    card.appendChild(note);
  }

  const languageOptions=["English","Yoruba","Igbo","Hausa","Pidgin"];
  function renderLanguages() {
    const source=$("datingLanguages");
    if(!source || $("tmLanguagePicker")) return;
    source.type="hidden";
    const wrap=document.createElement("div"); wrap.id="tmLanguagePicker"; wrap.className="tm-language-picker";
    const chips=document.createElement("div"); chips.className="tm-language-chips";
    const custom=document.createElement("input"); custom.type="text"; custom.id="tmOtherLanguage"; custom.placeholder="Add another language";
    custom.maxLength=40;
    const add=document.createElement("button"); add.type="button"; add.textContent="Add other";
    function current(){return new Set(source.value.split(",").map(v=>v.trim()).filter(Boolean));}
    function save(set){source.value=Array.from(set).join(", "); chips.replaceChildren();
      Array.from(set).forEach(name=>{
        const chip=document.createElement("button"); chip.type="button"; chip.className="tm-language-chip selected"; chip.textContent="✓ "+name;
        chip.setAttribute("aria-label","Remove "+name);
        chip.addEventListener("click",()=>{const next=current();next.delete(name);save(next);});
        chips.appendChild(chip);
      });
      languageOptions.forEach(name=>{
        if(set.has(name)) return;
        const chip=document.createElement("button");chip.type="button";chip.className="tm-language-chip";chip.textContent=name;
        chip.addEventListener("click",()=>{const next=current();next.add(name);save(next);});
        chips.appendChild(chip);
      });
    }
    add.addEventListener("click",()=>{
      const name=custom.value.trim();
      if(!name)return;
      const next=current(); if(next.size>=8 && !next.has(name)){custom.setCustomValidity("Choose up to 8 languages.");custom.reportValidity();return;}
      custom.setCustomValidity("");next.add(name);custom.value="";save(next);
    });
    custom.addEventListener("keydown",e=>{if(e.key==="Enter"){e.preventDefault();add.click();}});
    wrap.append(chips,custom,add); source.insertAdjacentElement("afterend",wrap);
    save(current());
    window.tmRenderLanguages=()=>save(current());
  }

  function applyModes(savedModes) {
    Object.entries(preferenceIds).forEach(([key,id])=>{
      const mode=(savedModes && savedModes[key]) || "preference";
      modes[key]=mode;
      const select=$(id);
      const row=select?.closest(".tm-preference-row");
      row?.querySelectorAll(".tm-mode-control button").forEach(button=>button.setAttribute("aria-pressed",String(button.dataset.mode===mode)));
    });
  }
  window.tmGetPartnerPreferenceModes=()=>({...modes});
  window.tmApplyPartnerPreferenceModes=applyModes;

  function enhance() {
    buildIdentityField();
    buildInterestChips();
    buildPreferenceModes();
    applyModes(modes);
    renderLanguages();
    makeAccordion(document.querySelector("#datingLifestyleSection > .member-card"),"Things I enjoy",true);
    makeAccordion(document.querySelector("#datingLifestyleSection > .member-card:nth-of-type(2)"),"My lifestyle (optional)",false);
    document.querySelectorAll("#datingLifestyleSection .tm-accordion-body, #datingProfileExtras .tm-accordion-body").forEach(body=>{
      Array.from(body.querySelectorAll("label[for]")).forEach(label=>{
        const control=$(label.htmlFor);
        if(!control || control.closest(".tm-field-row") || control.type==="hidden") return;
        const row=document.createElement("div");row.className="tm-field-row";
        label.parentNode.insertBefore(row,label);row.append(label,control);
      });
    });
    makeAccordion($("datingPartnerPreferences"),"Who would be a good match?",false);
    makeAccordion($("datingProfileExtras"),"More about my dating style",false);
    const count=$("datingInterestCount");
    if(count) count.textContent=(document.querySelectorAll('input[name="datingInterest"]:checked').length)+" of 10 selected";
    const save=$("saveProfile");
    if(save && !save.dataset.tmSticky){save.dataset.tmSticky="true";save.classList.add("tm-sticky-profile-save");}
  }

  function wrapLoaders() {
    if(typeof window.loadMyDatingDetails==="function" && !window.loadMyDatingDetails.__tmWrapped){
      const original=window.loadMyDatingDetails;
      const wrapped=async function(){const result=await original.apply(this,arguments);window.tmRenderLanguages?.();return result;};
      wrapped.__tmWrapped=true;window.loadMyDatingDetails=wrapped;
    }
  }

  document.addEventListener("DOMContentLoaded",()=>{
    enhance();
    wrapLoaders();
    const form=$("profileForm");
    if(form && !form.dataset.tmSubmitWrapped){
      form.dataset.tmSubmitWrapped="true";
      const original=form.onsubmit;
      form.onsubmit=async function(event){
        const languageInput=$("datingLanguages");
        const other=$("tmOtherLanguage");
        if(other?.value.trim()){
          const values=new Set((languageInput?.value||"").split(",").map(v=>v.trim()).filter(Boolean));
          values.add(other.value.trim()); if(languageInput)languageInput.value=Array.from(values).slice(0,8).join(", ");
        }
        if(typeof original==="function") await original.call(this,event);
        const status=$("discoverStatus");
        const button=$("saveProfile");
        if(status && /profile saved successfully/i.test(status.textContent||"")){
          const old=button?.textContent;
          if(button){button.textContent="Saved ✓";button.classList.add("tm-saved");}
          const toast=document.createElement("div");
          toast.className="tm-profile-saved-toast";
          toast.textContent="Saved ✓";
          toast.setAttribute("role","status");
          document.body.appendChild(toast);
          setTimeout(()=>toast.remove(),2200);
          setTimeout(()=>{if(button){button.textContent=old||"Save profile and discover →";button.classList.remove("tm-saved");}},2200);
        }
      };
    }
    document.querySelectorAll('input[name="datingInterest"]').forEach(input=>input.addEventListener("change",()=>{
      const selected=document.querySelectorAll('input[name="datingInterest"]:checked').length;
      const counter=$("datingInterestCount"); if(counter)counter.textContent=selected+" of 10 selected";
    }));
  });
  if(document.readyState!=="loading") enhance();
})();
