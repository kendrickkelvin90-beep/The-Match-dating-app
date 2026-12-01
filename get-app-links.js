/* Adds installation links without changing app workflows or account logic. */
(function () {
  "use strict";
  var path = "/get-app.html";
  function makeLink(label) {
    var a = document.createElement("a");
    a.href = path;
    a.textContent = label || "Get the app";
    a.className = "match-get-app-link";
    a.style.cssText = "display:inline-flex;align-items:center;gap:6px;color:#d8b66a;font-weight:700;text-decoration:none;padding:8px 10px;border-radius:10px";
    return a;
  }
  function addFooterLink() {
    var footer = document.querySelector("footer, [role='contentinfo']");
    if (footer && !footer.querySelector('a[href="/get-app.html"]')) footer.appendChild(makeLink("Get the app"));
  }
  function addProfileLink() {
    var candidates = Array.from(document.querySelectorAll("a,button,[role='tab'],nav *"));
    var profile = candidates.find(function (el) { return (el.textContent || "").trim().toLowerCase() === "profile"; });
    if (profile && profile.parentElement && !profile.parentElement.querySelector('a[href="/get-app.html"]')) {
      var link = makeLink("Get the app");
      link.style.margin = "6px 0";
      profile.parentElement.appendChild(link);
    }
  }
  function addSignupSuccessLink() {
    var nodes = Array.from(document.querySelectorAll("main,section,[role='status'],[role='alert'],.success,.success-screen"));
    var success = nodes.find(function (el) {
      var t = (el.textContent || "").toLowerCase();
      return t.length < 1800 && /(account created|welcome to the match|successfully signed up|registration successful|account successfully created)/.test(t);
    });
    if (success && !success.querySelector('a[href="/get-app.html"]')) success.appendChild(makeLink("Get the app"));
  }
  function run() { addFooterLink(); addProfileLink(); addSignupSuccessLink(); }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", run, { once: true }); else run();
  var observer = new MutationObserver(function () { run(); });
  observer.observe(document.documentElement, { childList: true, subtree: true });
  window.setTimeout(function () { observer.disconnect(); }, 30000);
})();