/* The Match — custom native-feel video controls. No media URLs or access rules are changed. */
(() => {
  "use strict";
  const GOLD = "#C9A24B";
  const wired = new WeakSet();

  const formatTime = value => {
    if (!Number.isFinite(value) || value < 0) return "0:00";
    const seconds = Math.floor(value);
    return Math.floor(seconds / 60) + ":" + String(seconds % 60).padStart(2, "0");
  };

  function installPlayer(video) {
    if (!(video instanceof HTMLVideoElement) || wired.has(video)) return;
    if (video.id === "verificationCamera" || video.classList.contains("chat-media-inline")) return;
    // Story playback has its own gesture controls and a dedicated video timeline.
    // Do not inject the generic player overlay (play/pause and speaker buttons) into Stories.
    if (video.closest(".tm-story-viewer")) return;
    if (video.closest("#chatMediaPreviewStage") && video.dataset.nativePlayerPreview === "skip") return;
    wired.add(video);

    video.removeAttribute("controls");
    video.controls = false;
    video.setAttribute("controlsList", "nodownload noremoteplayback");
    video.disablePictureInPicture = true;
    video.setAttribute("disablepictureinpicture", "");
    video.setAttribute("playsinline", "");
    video.playsInline = true;

    const host = video.parentElement;
    if (!host) return;
    const previousPosition = getComputedStyle(host).position;
    if (previousPosition === "static") host.style.position = "relative";

    const ui = document.createElement("div");
    ui.className = "tm-native-video-ui";
    ui.innerHTML = '<button type="button" class="tm-video-close" aria-label="Close video">×</button><button type="button" class="tm-video-centre" aria-label="Play video">▶</button><div class="tm-video-bottom"><input class="tm-video-seek" type="range" min="0" max="1000" value="0" aria-label="Video progress"><div class="tm-video-meta"><span class="tm-video-time">0:00 / 0:00</span><button type="button" class="tm-video-mute" aria-label="Mute video">♫</button></div></div><div class="tm-video-loading" aria-label="Loading video"><span></span></div><div class="tm-video-error" role="alert"><span>Video could not be played.</span><button type="button" class="tm-video-retry">Retry</button></div>';
    host.appendChild(ui);

    const centre = ui.querySelector(".tm-video-centre");
    const close = ui.querySelector(".tm-video-close");
    const seek = ui.querySelector(".tm-video-seek");
    const time = ui.querySelector(".tm-video-time");
    const mute = ui.querySelector(".tm-video-mute");
    const loading = ui.querySelector(".tm-video-loading");
    const error = ui.querySelector(".tm-video-error");
    let hideTimer = 0;
    let touchStartY = null;

    const isStory = video.style.position === "absolute" && video.parentElement === host;
    if (isStory) close.hidden = true; // Stories already provide their own close X and swipe-down dismissal.
    loading.hidden = true;
    const setPlayingUI = () => {
      centre.textContent = video.paused ? "▶" : "Ⅱ";
      centre.setAttribute("aria-label", video.paused ? "Play video" : "Pause video");
    };
    const showUI = () => {
      ui.classList.remove("is-hidden");
      clearTimeout(hideTimer);
      if (!video.paused) hideTimer = setTimeout(() => ui.classList.add("is-hidden"), 2500);
    };
    const updateProgress = () => {
      const duration = Number.isFinite(video.duration) ? video.duration : 0;
      seek.value = duration > 0 ? String(Math.round(video.currentTime / duration * 1000)) : "0";
      seek.style.setProperty("--tm-video-progress", duration > 0 ? (video.currentTime / duration * 100) + "%" : "0%");
      time.textContent = formatTime(video.currentTime) + " / " + formatTime(duration);
    };
    const togglePlay = () => {
      if (video.paused) {
        video.play().catch(() => showError());
        if (isStory) video.dispatchEvent(new Event("tm-native-video-play"));
      } else {
        video.pause();
        if (isStory) video.dispatchEvent(new Event("tm-native-video-pause"));
      }
      setPlayingUI();
      showUI();
    };
    const showError = () => {
      loading.hidden = true;
      error.classList.add("is-visible");
      showUI();
    };
    const closePlayer = () => {
      const dialog = video.closest('[role="dialog"]') || video.closest("#chatMediaFullViewer");
      const closeButton = dialog?.querySelector('[aria-label*="Close"], [aria-label*="close"]');
      if (closeButton && closeButton !== close) closeButton.click();
      else {
        const storyClose = document.querySelector('[aria-label*="Close Story"], [aria-label*="close story"], .tm-story-close');
        if (storyClose) storyClose.click();
        else if (dialog) dialog.remove();
      }
    };

    centre.addEventListener("click", event => { event.stopPropagation(); togglePlay(); });
    close.addEventListener("click", event => { event.stopPropagation(); closePlayer(); });
    mute.addEventListener("click", event => {
      event.stopPropagation();
      video.muted = !video.muted;
      mute.textContent = video.muted ? "♫̸" : "♫";
      mute.setAttribute("aria-label", video.muted ? "Unmute video" : "Mute video");
      showUI();
    });
    seek.addEventListener("input", () => {
      if (Number.isFinite(video.duration) && video.duration > 0) video.currentTime = Number(seek.value) / 1000 * video.duration;
      updateProgress();
      showUI();
    });
    ui.querySelector(".tm-video-retry").addEventListener("click", event => {
      event.stopPropagation();
      error.classList.remove("is-visible");
      loading.hidden = false;
      video.load();
      video.play().catch(() => { if (video.error) showError(); });
      showUI();
    });
    video.addEventListener("click", event => {
      event.stopPropagation();
      togglePlay();
    });
    host.addEventListener("pointerdown", event => {
      if (event.target.closest(".tm-native-video-ui")) return;
      touchStartY = event.clientY;
    }, { passive: true });
    host.addEventListener("pointerup", event => {
      if (touchStartY !== null && event.clientY - touchStartY > 90) closePlayer();
      touchStartY = null;
    }, { passive: true });
    host.addEventListener("pointercancel", () => { touchStartY = null; }, { passive: true });

    video.addEventListener("loadstart", () => { loading.hidden = false; error.classList.remove("is-visible"); });
    video.addEventListener("waiting", () => { loading.hidden = false; });
    video.addEventListener("canplay", () => { loading.hidden = true; });
    video.addEventListener("playing", () => { loading.hidden = true; setPlayingUI(); showUI(); });
    video.addEventListener("pause", setPlayingUI);
    video.addEventListener("timeupdate", updateProgress);
    video.addEventListener("loadedmetadata", updateProgress);
    video.addEventListener("durationchange", updateProgress);
    video.addEventListener("error", showError);
    video.addEventListener("ended", setPlayingUI);
    host.addEventListener("click", event => {
      if (!event.target.closest(".tm-native-video-ui")) showUI();
    });
    updateProgress();
    setPlayingUI();
    if (video.readyState < 3 && video.currentSrc) loading.hidden = false;
    if (video.autoplay) video.play().catch(() => {});
  }

  const scan = root => {
    if (root instanceof HTMLVideoElement) installPlayer(root);
    root.querySelectorAll?.("video").forEach(installPlayer);
  };
  const start = () => {
    scan(document);
    new MutationObserver(records => records.forEach(record => record.addedNodes.forEach(node => {
      if (node.nodeType === 1) scan(node);
    }))).observe(document.documentElement, { childList: true, subtree: true });
  };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", start, { once: true });
  else start();
})();
