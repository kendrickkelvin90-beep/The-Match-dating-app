/* Optional profile icebreakers: owner editing, consent-gated profile display, tap-to-use openers. */
(function () {
  "use strict";

  const PROMPTS = [
    ["perfect_sunday", "My perfect Sunday looks like…"],
    ["small_joy", "A small thing that makes me happy…"],
    ["talk_for_hours", "I could talk for hours about…"],
    ["win_me_over", "The quickest way to win me over…"],
    ["current_goal", "A goal I'm working towards…"],
    ["ideal_first_hangout", "My ideal first hangout…"],
    ["surprising_fact", "Something people are surprised to learn…"],
    ["comfort_food", "My comfort food is…"],
    ["never_skip_song", "A song I never skip…"],
    ["value_most", "One thing I value most…"]
  ];
  const promptMap = new Map(PROMPTS);
  const $ = id => document.getElementById(id);

  function readEditor() {
    const rows = Array.from(document.querySelectorAll("[data-tm-prompt-slot]"));
    return rows.map(row => ({
      id: row.querySelector("select")?.value || "",
      answer: row.querySelector("textarea")?.value.trim() || ""
    })).filter(item => item.id && item.answer);
  }

  function renderEditor(saved = []) {
    const host = $("tmProfilePromptEditor");
    if (!host) return;
    host.replaceChildren();
    for (let slot = 0; slot < 3; slot++) {
      const savedItem = saved[slot] || {};
      const row = document.createElement("div");
      row.dataset.tmPromptSlot = String(slot);
      row.style.cssText = "display:grid;gap:7px;padding:12px 0;border-bottom:1px solid rgba(180,160,125,.16)";
      const label = document.createElement("label");
      label.textContent = "Prompt " + (slot + 1);
      label.style.cssText = "font-weight:700;font-size:13px";
      const select = document.createElement("select");
      select.setAttribute("aria-label", "Choose profile prompt " + (slot + 1));
      const empty = document.createElement("option");
      empty.value = "";
      empty.textContent = "Choose a prompt (optional)";
      select.appendChild(empty);
      PROMPTS.forEach(([id, question]) => {
        const option = document.createElement("option");
        option.value = id;
        option.textContent = question;
        select.appendChild(option);
      });
      select.value = savedItem.id || "";
      const answer = document.createElement("textarea");
      answer.maxLength = 200;
      answer.rows = 2;
      answer.placeholder = "Write your answer (up to 200 characters)";
      answer.value = savedItem.answer || "";
      answer.style.cssText = "width:100%;box-sizing:border-box;min-height:68px;resize:vertical";
      const count = document.createElement("small");
      count.textContent = answer.value.length + "/200";
      answer.addEventListener("input", () => count.textContent = answer.value.length + "/200");
      select.addEventListener("change", () => {
        const chosen = Array.from(host.querySelectorAll("select")).map(el => el.value).filter(Boolean);
        if (chosen.filter(value => value === select.value).length > 1) {
          select.value = "";
          const note = $("tmPromptEditorStatus");
          if (note) note.textContent = "Choose each prompt only once.";
        }
      });
      row.append(label, select, answer, count);
      host.appendChild(row);
    }
  }

  function installEditor() {
    const extras = $("datingProfileExtras");
    if (!extras || $("tmProfilePromptCard")) return;
    const card = document.createElement("section");
    card.id = "tmProfilePromptCard";
    card.style.cssText = "margin:16px 0;padding:14px;border-radius:16px;background:rgba(180,150,95,.07);";
    const heading = document.createElement("h3");
    heading.textContent = "Conversation starters";
    const help = document.createElement("p");
    help.className = "small";
    help.textContent = "Answer up to three prompts. They appear on your profile only when “Show these dating details on my profile” is enabled.";
    const host = document.createElement("div");
    host.id = "tmProfilePromptEditor";
    const status = document.createElement("p");
    status.id = "tmPromptEditorStatus";
    status.className = "small";
    status.setAttribute("role", "status");
    card.append(heading, help, host, status);
    const sharing = $("shareDatingProfileExtras");
    if (sharing?.parentElement) sharing.parentElement.insertAdjacentElement("beforebegin", card);
    else extras.appendChild(card);
    renderEditor();
  }

  async function loadOwnPrompts() {
    if (typeof currentUser === "undefined" || !currentUser?.id || typeof db === "undefined") return;
    const { data, error } = await db.from("member_dating_details")
      .select("profile_prompts")
      .eq("user_id", currentUser.id)
      .maybeSingle();
    if (error) throw error;
    renderEditor(Array.isArray(data?.profile_prompts) ? data.profile_prompts : []);
  }

  async function saveOwnPrompts() {
    if (typeof currentUser === "undefined" || !currentUser?.id || typeof db === "undefined") return;
    const note = $("tmPromptEditorStatus");
    const prompts = readEditor();
    const selected = Array.from(document.querySelectorAll("#tmProfilePromptEditor select"))
      .map(el => el.value).filter(Boolean);
    if (new Set(selected).size !== selected.length) throw new Error("Choose each prompt only once.");
    if (prompts.length > 3) throw new Error("Choose up to three prompts.");
    const { error } = await db.from("member_dating_details").upsert({
      user_id: currentUser.id,
      profile_prompts: prompts,
      updated_at: new Date().toISOString()
    }, { onConflict: "user_id" });
    if (error) throw error;
    if (note) note.textContent = "Your prompts have been saved.";
  }

  function appendPromptCards(container, prompts, memberId) {
    if (!container || !Array.isArray(prompts) || !prompts.length) return;
    const section = document.createElement("section");
    section.className = "tm-profile-icebreakers";
    section.style.cssText = "display:grid;gap:10px;margin:18px 0;padding:14px;border-radius:16px;background:rgba(180,150,95,.08)";
    const title = document.createElement("h3");
    title.textContent = "Get to know me";
    section.appendChild(title);
    prompts.slice(0, 3).forEach(item => {
      const question = promptMap.get(item.id);
      const answer = String(item.answer || "").trim();
      if (!question || !answer) return;
      const card = document.createElement("div");
      card.style.cssText = "padding:10px 0;border-bottom:1px solid rgba(180,160,125,.15)";
      const q = document.createElement("strong");
      q.textContent = question;
      const a = document.createElement("p");
      a.className = "small";
      a.textContent = answer;
      const use = document.createElement("button");
      use.type = "button";
      use.className = "btn secondary";
      use.textContent = "Use as conversation starter";
      use.style.cssText = "margin-top:7px;min-height:38px";
      use.addEventListener("click", () => {
        const draft = "Your answer to “" + question.replace(/[.…]+$/, "") +
          "” caught my attention — I'd love to hear more.";
        const pending = { userId: memberId, text: draft, expiresAt: Date.now() + 15000 };
        window.tmPendingIcebreaker = pending;
        setTimeout(() => {
          if (window.tmPendingIcebreaker === pending) window.tmPendingIcebreaker = null;
        }, 15000);
        $("messageMemberButton")?.click();
      });
      card.append(q, a, use);
      section.appendChild(card);
    });
    if (section.children.length > 1) container.appendChild(section);
  }

  function installProfileDisplay() {
    if (typeof window.openMemberProfile === "function" && !window.openMemberProfile.__tmIcebreakersWrapped) {
      const original = window.openMemberProfile;
      const wrapped = async function(memberId) {
        await original.apply(this, arguments);
        try {
          if (!memberId || typeof db === "undefined") return;
          const { data, error } = await db.rpc("get_shared_profile_extras", { p_user_ids: [memberId] });
          if (error) throw error;
          const row = (data || []).find(item => item.user_id === memberId);
          if (row?.profile_prompts) appendPromptCards($("memberProfileDetails"), row.profile_prompts, memberId);
        } catch (error) {
          console.warn("Profile icebreakers could not be loaded:", error);
        }
      };
      wrapped.__tmIcebreakersWrapped = true;
      window.openMemberProfile = wrapped;
    }
  }

  function installChatDraft() {
    if (typeof window.openChat !== "function" || window.openChat.__tmIcebreakersWrapped) return;
    const original = window.openChat;
    const wrapped = async function(userId) {
      const result = await original.apply(this, arguments);
      const pending = window.tmPendingIcebreaker;
      if (pending && pending.userId === userId && pending.expiresAt > Date.now()) {
        const input = $("chatMessageInput");
        if (input) {
          input.value = pending.text;
          input.dispatchEvent(new Event("input", { bubbles: true }));
          input.focus();
          input.setSelectionRange(input.value.length, input.value.length);
        }
        window.tmPendingIcebreaker = null;
      }
      return result;
    };
    wrapped.__tmIcebreakersWrapped = true;
    window.openChat = wrapped;
  }

  document.addEventListener("DOMContentLoaded", () => {
    installEditor();
    installProfileDisplay();
    installChatDraft();

    if (typeof window.loadMyDatingDetails === "function" && !window.loadMyDatingDetails.__tmIcebreakersWrapped) {
      const original = window.loadMyDatingDetails;
      const wrapped = async function() {
        const result = await original.apply(this, arguments);
        await loadOwnPrompts();
        return result;
      };
      wrapped.__tmIcebreakersWrapped = true;
      window.loadMyDatingDetails = wrapped;
    }

    const form = $("profileForm");
    if (form && !form.dataset.tmIcebreakersSubmitWrapped) {
      form.dataset.tmIcebreakersSubmitWrapped = "true";
      const original = form.onsubmit;
      if (typeof original === "function") {
        form.onsubmit = async function(event) {
          await original.call(this, event);
          const saveStatus = $("discoverStatus")?.textContent || "";
          if (/profile saved successfully/i.test(saveStatus)) {
            try {
              await saveOwnPrompts();
            } catch (error) {
              if ($("tmPromptEditorStatus")) $("tmPromptEditorStatus").textContent = "Could not save prompts: " + (error?.message || error);
              if ($("profileStatus")) $("profileStatus").textContent = "Your profile saved, but your conversation starters could not be saved. Please try again.";
            }
          }
        };
      }
    }
  });
})();
