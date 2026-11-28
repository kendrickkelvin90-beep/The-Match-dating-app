/* The Match Native Design System bootstrap.
   Deliberately presentation-only: no auth, storage, network, or app-state mutations. */
(() => {
  'use strict';
  const root = document.documentElement;
  // Keep the first rollout isolated to Discover; auth and all other screens stay untouched.
  if (!document.querySelector('#discover') || root.dataset.matchNativeDesign === 'ready') return;
  root.dataset.matchNativeDesign = 'ready';

  const sprite = '/assets/match-icons.svg';
  const allowed = new Set(['discover','heart','message','location','user','sparkle','coin','shield','calendar','settings','chevron-left','close','search','filter','camera','gift','check']);
  const icon = (name, className = '') => {
    if (!allowed.has(name)) return '';
    const safeClass = String(className).replace(/[^a-zA-Z0-9 _-]/g, '');
    return '<svg class="tm-icon ' + safeClass + '" aria-hidden="true" focusable="false"><use href="' + sprite + '#' + name + '"></use></svg>';
  };

  window.MatchDesign = Object.freeze({
    version: '1.0.0',
    icon,
    mountIcon(element, name, className) {
      if (!element || !allowed.has(name)) return false;
      element.innerHTML = icon(name, className);
      return true;
    }
  });
})();
