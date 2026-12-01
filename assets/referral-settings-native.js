(() => {
  "use strict";
  const $ = id => document.getElementById(id);
  const referralPage = $("referralsPage");
  const settingsPage = $("settings");
  if (!referralPage || !settingsPage) return;

  let toastTimer = null;
  let lastRewardCount = null;
  let initialReferralLoad = true;
  let pullStartY = null;
  const toast = message => {
    let node = $("tmReferralToast");
    if (!node) {
      node = document.createElement("div");
      node.id = "tmReferralToast";
      node.setAttribute("role", "status");
      node.setAttribute("aria-live", "polite");
      document.body.appendChild(node);
    }
    node.textContent = message;
    node.classList.add("is-visible");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => node.classList.remove("is-visible"), 2400);
  };
  const celebrate = message => {
    let layer = $("tmReferralCelebration");
    if (!layer) {
      layer = document.createElement("div");
      layer.id = "tmReferralCelebration";
      layer.setAttribute("aria-hidden", "true");
      document.body.appendChild(layer);
    }
    layer.replaceChildren();
    const label = document.createElement("span");
    label.textContent = message || "A referral reward is yours!";
    layer.appendChild(label);
    toast("Reward added to your account");
    setTimeout(() => layer.remove(), 1000);
  };

  const ladder = [
    { count: 1, label: "10 coins", short: "10 coins", icon: "◈" },
    { count: 3, label: "30 coins", short: "30 coins", icon: "◈" },
    { count: 5, label: "24-hour boost", short: "1 free boost", icon: "✦" },
    { count: 10, label: "3 Premium days + 50 coins", short: "3 Premium days + 50 coins", icon: "♛" },
    { count: 20, label: "7 Premium days", short: "7 Premium days", icon: "♛" },
    { count: 50, label: "30 Premium days + Top Ambassador badge", short: "Top Ambassador rewards", icon: "✧" }
  ];
  function renderReferralProgress() {
    const successful = Math.max(0, Number($("successfulReferralCount")?.textContent || 0));
    const pending = Math.max(0, Number($("pendingReferralCount")?.textContent || 0));
    const next = ladder.find(item => successful < item.count);
    const previous = next ? (ladder[ladder.indexOf(next) - 1]?.count || 0) : 50;
    const percent = next ? Math.max(0, Math.min(100, ((successful - previous) / (next.count - previous)) * 100)) : 100;
    const remaining = next ? next.count - successful : 0;
    const progressText = next
      ? remaining + " more referral" + (remaining === 1 ? "" : "s") + " for " + next.short
      : "You’ve unlocked every referral milestone!";
    const heroText = $("referralHeroProgressText");
    if (heroText) heroText.textContent = progressText;
    const bar = $("referralProgressBar");
    if (bar) bar.style.width = percent + "%";
    const timeline = $("referralMilestoneTimeline");
    if (!timeline) return;
    timeline.replaceChildren();
    ladder.forEach((item, index) => {
      const earned = successful >= item.count;
      const isNext = !earned && next === item;
      const row = document.createElement("div");
      row.className = "tm-referral-milestone" + (earned ? " is-earned" : isNext ? " is-next" : " is-locked");
      if (isNext) row.setAttribute("aria-current", "step");
      const icon = document.createElement("span");
      icon.className = "tm-referral-milestone-icon";
      icon.textContent = earned ? "✓" : item.icon;
      const copy = document.createElement("span");
      copy.className = "tm-referral-milestone-copy";
      const title = document.createElement("strong");
      title.textContent = item.label;
      const detail = document.createElement("small");
      detail.textContent = earned ? "Reward unlocked" : isNext ? "Your next reward" : "Keep inviting friends";
      copy.append(title, detail);
      const count = document.createElement("span");
      count.className = "tm-referral-milestone-count";
      count.textContent = item.count + " referrals";
      row.append(icon, copy, count);
      timeline.appendChild(row);
    });
    const empty = $("referralEmptyState");
    if (empty) empty.hidden = successful + pending > 0;
    const nextReward = $("referralNextReward");
    const progressCount = $("referralProgressCount");
    if (nextReward) nextReward.textContent = next ? "Next reward: " + next.label : "All milestones reached";
    if (progressCount) progressCount.textContent = next ? successful + " / " + next.count : "50 / 50";
  }

  function syncReferralLink() {
    const input = $("referralLink");
    const text = $("referralLinkText");
    if (input && text) text.textContent = input.value || "Your invite link is loading…";
  }
  function syncSettingsProfile() {
    const sourceAvatar = $("profileHomeAvatar");
    const targetAvatar = $("settingsProfileAvatar");
    const sourceName = $("profileHomeName");
    const targetName = $("settingsProfileName");
    if (sourceAvatar && targetAvatar) {
      const image = sourceAvatar.querySelector("img");
      if (image) {
        const clone = image.cloneNode(false);
        clone.alt = "";
        targetAvatar.replaceChildren(clone);
      } else if (sourceAvatar.textContent.trim()) {
        targetAvatar.textContent = sourceAvatar.textContent.trim().slice(0, 2);
      }
    }
    if (sourceName && targetName && sourceName.textContent.trim()) {
      targetName.textContent = sourceName.textContent.trim();
    }
  }

  const code = $("referralCode");
  const link = $("referralLink");
  const rewards = $("referralRewardsList");
  const status = $("referralsStatus");
  const balance = $("cwBalance");
  const syncBalance = () => {
    const chip = $("referralCoinBalance");
    if (chip && balance) chip.textContent = "◈ " + balance.textContent.replace(/\s*coins?$/i, "").trim();
  };
  const countRewards = () => {
    if (!rewards) return 0;
    return [...rewards.children].filter(node => /referrals\s*·/i.test(node.textContent || "")).length;
  };
  if (code || link) {
    const observer = new MutationObserver(() => {
      syncReferralLink();
      renderReferralProgress();
      syncBalance();
    });
    if (code) observer.observe(code, { childList: true, characterData: true, subtree: true });
    if (rewards) observer.observe(rewards, { childList: true, characterData: true, subtree: true });
    if (status) observer.observe(status, { childList: true, characterData: true, subtree: true });
    if (balance) observer.observe(balance, { childList: true, characterData: true, subtree: true });
    if (rewards) observer.observe(rewards, { childList: true, subtree: true });
  }
  if (rewards) {
    const rewardObserver = new MutationObserver(() => {
      requestAnimationFrame(() => {
        const count = countRewards();
        const countNode = $("referralRewardsEarnedCount");
        const historyCount = $("referralHistoryCount");
        if (countNode) countNode.textContent = String(count);
        if (historyCount) historyCount.textContent = count + " earned";
        if (lastRewardCount === null) lastRewardCount = count;
        else if (lastRewardCount !== null && count > lastRewardCount && !initialReferralLoad) {
          lastRewardCount = count;
          celebrate("Referral reward unlocked!");
        }
      });
    });
    rewardObserver.observe(rewards, { childList: true, subtree: true });
  }
  const errorObserver = new MutationObserver(() => {
    const statusText = status?.textContent || "";
    const failed = /could not load referrals|please try again/i.test(statusText);
    const error = $("referralErrorState");
    if (error) error.hidden = !failed;
    referralPage.classList.toggle("is-loading", /loading referral details/i.test(statusText));
    if (/referral dashboard updated/i.test(statusText)) {
      initialReferralLoad = false;
      const count = countRewards();
      if (lastRewardCount === null && count > 0) lastRewardCount = count;
    }
  });
  if (status) errorObserver.observe(status, { childList: true, characterData: true, subtree: true });

  // Preserve the existing referral RPC/data loader; this layer only formats its returned data.
  renderReferralProgress();
  syncReferralLink();
  syncSettingsProfile();
  syncBalance();

  // Native copy feedback replaces blocking browser alerts while keeping the existing IDs/actions.
  document.addEventListener("click", async event => {
    const copyCode = event.target.closest("#copyReferralCode");
    const copyLink = event.target.closest("#copyReferralLink");
    if (!copyCode && !copyLink) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    const value = copyCode ? $("referralCode")?.textContent.trim() : $("referralLink")?.value;
    if (!value || value === "Loading…" || value === "Loading...") {
      toast("Your invite details are still loading");
      return;
    }
    try {
      await navigator.clipboard.writeText(value);
      toast(copyCode ? "Invite code copied" : "Invite link copied");
    } catch (_) {
      const field = document.createElement("textarea");
      field.value = value;
      field.setAttribute("readonly", "");
      field.style.position = "fixed";
      field.style.opacity = "0";
      document.body.appendChild(field);
      field.select();
      const copied = document.execCommand("copy");
      field.remove();
      toast(copied ? (copyCode ? "Invite code copied" : "Invite link copied") : "Could not copy. Please try again.");
    }
  }, true);

  // Pull-to-refresh uses the already existing referral dashboard loader.
  referralPage.addEventListener("touchstart", event => {
    if (window.scrollY <= 2 && event.touches.length === 1) pullStartY = event.touches[0].clientY;
    else pullStartY = null;
  }, { passive: true });
  referralPage.addEventListener("touchend", event => {
    if (pullStartY === null || !event.changedTouches.length) return;
    const distance = event.changedTouches[0].clientY - pullStartY;
    pullStartY = null;
    if (distance < 68 || window.scrollY > 2) return;
    const indicator = $("referralPullIndicator");
    if (indicator) {
      indicator.textContent = "↻ Refreshing your rewards…";
      indicator.classList.add("is-visible");
    }
    if (typeof window.loadReferralDashboard === "function") {
      Promise.resolve(window.loadReferralDashboard()).finally(() => {
        if (indicator) {
          indicator.textContent = "✓ Updated";
          setTimeout(() => {
            indicator.classList.remove("is-visible");
            indicator.textContent = "↓ Pull to refresh";
          }, 900);
        }
      });
    } else $("refreshReferrals")?.click();
  }, { passive: true });

  if ($("settingsEditProfile")) {
    $("settingsEditProfile").onclick = () => $("editMyProfile")?.click();
  }
  $("settingsOpenCoinWallet")?.addEventListener("click", () => {
    if (typeof window.show === "function") window.show("coinWalletPage");
    else document.querySelector('#bottomNavigation [data-page="coinWalletPage"]')?.click();
  });
  $("settingsProfileSummary")?.addEventListener("click", event => {
    if (event.target.closest("button")) return;
    $("settingsEditProfile")?.click();
  });
  const profileSource = $("profileHomeAvatar")?.parentElement;
  if (profileSource) new MutationObserver(syncSettingsProfile).observe(profileSource, { childList: true, characterData: true, subtree: true });
  if ($("profileHomeName")) new MutationObserver(syncSettingsProfile).observe($("profileHomeName"), { childList: true, characterData: true, subtree: true });
  document.addEventListener("click", event => {
    if (event.target.closest('#bottomNavigation [data-page="settings"]') || event.target.closest("#openSettingsFromProfile") || event.target.closest("#openSettingsFromProfileHome")) {
      requestAnimationFrame(syncSettingsProfile);
    }
  });


  $("openReferralsFromProfile")?.addEventListener("click", async () => {
    if (typeof window.show === "function") window.show("referralsPage");
    if (typeof window.loadReferralDashboard === "function") await window.loadReferralDashboard();
  });
  $("backFromReferrals")?.addEventListener("click", event => {
    event.preventDefault();
    event.stopImmediatePropagation();
    if (typeof window.show === "function") window.show("profile");
  }, true);
  function placeConnectionBanner() {
    const banner = $("tm-network-status");
    if (!banner) return;
    const referralsVisible = !referralPage.classList.contains("hidden");
    const target = referralsVisible ? referralPage : document.body;
    if (banner.parentElement !== target) {
      if (referralsVisible) target.insertBefore(banner, target.firstChild);
      else target.appendChild(banner);
    }
    let retry = banner.querySelector(".tm-network-retry");
    if (!retry) {
      retry = document.createElement("button");
      retry.type = "button";
      retry.className = "tm-network-retry";
      retry.textContent = "Retry";
      retry.setAttribute("aria-label", "Retry connection");
      banner.appendChild(retry);
    }
  }
  const networkBannerObserver = new MutationObserver(() => {
    const banner = $("tm-network-status");
    if (!banner) return;
    placeConnectionBanner();
    if (!banner.querySelector(".tm-network-retry")) {
      const retry = document.createElement("button");
      retry.type = "button";
      retry.className = "tm-network-retry";
      retry.textContent = "Retry";
      retry.setAttribute("aria-label", "Retry connection");
      banner.appendChild(retry);
    }
  });
  networkBannerObserver.observe(document.body, { childList: true, subtree: true });
  networkBannerObserver.observe(referralPage, { attributes: true, attributeFilter: ["class"] });
  document.addEventListener("click", event => {
    const retry = event.target.closest("#tm-network-status .tm-network-retry");
    if (!retry) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    retry.textContent = "Retrying…";
    window.dispatchEvent(new Event("online"));
  }, true);
  placeConnectionBanner();
})();