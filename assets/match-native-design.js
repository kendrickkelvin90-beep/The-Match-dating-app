/* The Match Native Design System bootstrap.
   Deliberately presentation-only: no auth, storage, network, or app-state mutations. */
(() => {
  'use strict';
  const root = document.documentElement;
  if (root.dataset.matchNativeDesign === 'ready') return;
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


/* Stage 2 — navigation transitions, detail back controls and event filter/action sheets.
   No network, storage, authentication, or database operations are introduced. */
(() => {
  'use strict';
  const start = () => {
    const root = document.documentElement;
    const setDirection = direction => {
      root.dataset.tmNavDirection = direction;
      window.clearTimeout(setDirection.timer);
      setDirection.timer = window.setTimeout(() => delete root.dataset.tmNavDirection, 420);
    };

    document.addEventListener('click', event => {
      const button = event.target.closest('button');
      if (!button) return;
      if (button.closest('#bottomNavigation') || button.hasAttribute('data-page')) {
        setDirection('forward');
      } else if (
        /^backFrom/i.test(button.id || '') ||
        /^(closeMemberProfile|closeEventDetails|backFromChatHeader|backFromChatPage)$/.test(button.id || '') ||
        /^(←|‹|\u2039|Back)/.test((button.textContent || '').trim())
      ) {
        setDirection('back');
      }
    }, true);
    window.addEventListener('popstate', () => setDirection('back'), true);

    const panels = document.querySelectorAll('main .panel, #memberProfilePage, #discoveryPreferencesPage');
    const animatePanel = panel => {
      if (panel.classList.contains('hidden') || panel.style.display === 'none') return;
      panel.classList.remove('tm-page-motion-forward', 'tm-page-motion-back');
      const direction = root.dataset.tmNavDirection === 'back' ? 'back' : 'forward';
      panel.classList.add(direction === 'back' ? 'tm-page-motion-back' : 'tm-page-motion-forward');
      panel.addEventListener('animationend', () => {
        panel.classList.remove('tm-page-motion-forward', 'tm-page-motion-back');
      }, { once: true });
    };
    const observer = new MutationObserver(records => {
      for (const record of records) {
        if (record.type !== 'attributes' || record.attributeName !== 'class') continue;
        const wasHidden = String(record.oldValue || '').split(/\s+/).includes('hidden');
        if (wasHidden && !record.target.classList.contains('hidden')) animatePanel(record.target);
      }
    });
    panels.forEach(panel => observer.observe(panel, { attributes: true, attributeFilter: ['class'], attributeOldValue: true }));

    const profileBack = document.getElementById('closeMemberProfile');
    if (profileBack) {
      profileBack.textContent = '‹';
      profileBack.setAttribute('aria-label', 'Back');
      profileBack.title = 'Back';
    }

    const filterGrid = document.querySelector('#eventsBrowsePanel .events-date-grid');
    const quickFilters = document.querySelector('#eventsBrowsePanel .events-quick-filters');
    if (!filterGrid || !quickFilters || document.getElementById('tmEventFilterSheet')) return;

    const originalParent = filterGrid.parentNode;
    const originalNext = filterGrid.nextSibling;
    const trigger = document.createElement('button');
    trigger.type = 'button';
    trigger.className = 'tm-filter-sheet-trigger';
    trigger.setAttribute('aria-haspopup', 'dialog');
    trigger.setAttribute('aria-expanded', 'false');
    trigger.innerHTML = '<span aria-hidden="true">☷</span> More filters';
    quickFilters.insertAdjacentElement('afterend', trigger);

    const overlay = document.createElement('div');
    overlay.id = 'tmEventFilterSheet';
    overlay.className = 'tm-filter-sheet-overlay';
    overlay.hidden = true;
    overlay.setAttribute('role', 'presentation');
    const sheet = document.createElement('section');
    sheet.className = 'tm-filter-sheet-panel';
    sheet.setAttribute('role', 'dialog');
    sheet.setAttribute('aria-modal', 'true');
    sheet.setAttribute('aria-labelledby', 'tmEventFilterTitle');
    sheet.innerHTML = '<div class="tm-filter-sheet-grabber" aria-hidden="true"></div><div class="tm-filter-sheet-heading"><h3 id="tmEventFilterTitle">Filter events</h3><button type="button" class="tm-filter-sheet-close" aria-label="Close filters">×</button></div>';
    const apply = document.createElement('button');
    apply.type = 'button';
    apply.className = 'tm-filter-sheet-apply';
    apply.textContent = 'Show events';
    sheet.append(filterGrid, apply);
    overlay.appendChild(sheet);
    document.body.appendChild(overlay);

    const close = () => {
      overlay.classList.remove('is-open');
      overlay.hidden = true;
      trigger.setAttribute('aria-expanded', 'false');
      if (originalParent && originalParent.isConnected) {
        originalParent.insertBefore(filterGrid, originalNext && originalNext.parentNode === originalParent ? originalNext : null);
      }
      trigger.focus({ preventScroll: true });
      document.body.style.overflow = '';
    };
    const open = () => {
      overlay.hidden = false;
      requestAnimationFrame(() => overlay.classList.add('is-open'));
      trigger.setAttribute('aria-expanded', 'true');
      document.body.style.overflow = 'hidden';
      sheet.querySelector('input,select,button')?.focus({ preventScroll: true });
    };
    trigger.addEventListener('click', open);
    sheet.querySelector('.tm-filter-sheet-close').addEventListener('click', close);
    apply.addEventListener('click', close);
    overlay.addEventListener('click', event => { if (event.target === overlay) close(); });
    document.addEventListener('keydown', event => {
      if (event.key === 'Escape' && !overlay.hidden) close();
    });
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
})();


/* Stage 3 — accessible native-control presentation.
   The original select/checkbox/radio elements retain their values and listeners. */
(() => {
  'use strict';
  const PAGE_SELECTOR = '#discover,#messages,#callHistoryPage,#likes,#profile,#nearbyPage,#eventsPage,#memberProfilePage,#discoveryPreferencesPage,.tm-filter-sheet-panel,.event-details-modal';
  const SELECT_MARK = 'tmNativeSelectReady';
  let activeSelect = null;
  let previousOverflow = '';

  const getLabel = select => {
    const explicit = select.getAttribute('aria-label');
    if (explicit) return explicit.trim();
    const label = select.labels && select.labels[0];
    if (label) return label.textContent.replace(/\s+/g, ' ').trim();
    return 'Choose an option';
  };

  const updateTrigger = select => {
    const trigger = select.nextElementSibling;
    if (!trigger || !trigger.classList.contains('tm-native-select-trigger')) return;
    const option = select.selectedOptions && select.selectedOptions[0];
    trigger.textContent = option ? option.textContent.trim() : 'Choose an option';
    trigger.disabled = select.disabled;
    trigger.setAttribute('aria-label', getLabel(select) + ': ' + trigger.textContent);
  };

  const closeSheet = () => {
    const overlay = document.getElementById('tmNativeControlSheet');
    if (!overlay || overlay.hidden) return;
    overlay.classList.remove('is-open');
    overlay.hidden = true;
    document.body.style.overflow = previousOverflow;
    const trigger = activeSelect && activeSelect.nextElementSibling;
    if (trigger && trigger.classList.contains('tm-native-select-trigger')) {
      trigger.focus({ preventScroll: true });
    }
    activeSelect = null;
  };

  const ensureSheet = () => {
    let overlay = document.getElementById('tmNativeControlSheet');
    if (overlay) return overlay;
    overlay = document.createElement('div');
    overlay.id = 'tmNativeControlSheet';
    overlay.className = 'tm-control-sheet';
    overlay.hidden = true;
    overlay.innerHTML = '<section class="tm-control-sheet__panel" role="dialog" aria-modal="true" aria-labelledby="tmControlSheetTitle"><div class="tm-control-sheet__grabber" aria-hidden="true"></div><div class="tm-control-sheet__heading"><h3 id="tmControlSheetTitle">Choose an option</h3><button type="button" class="tm-control-sheet__close" aria-label="Close options">×</button></div><div class="tm-control-sheet__options" role="listbox"></div></section>';
    document.body.appendChild(overlay);
    overlay.addEventListener('click', event => {
      if (event.target === overlay || event.target.closest('.tm-control-sheet__close')) closeSheet();
    });
    return overlay;
  };

  const openSheet = select => {
    const overlay = ensureSheet();
    const panel = overlay.querySelector('.tm-control-sheet__panel');
    const heading = overlay.querySelector('#tmControlSheetTitle');
    const list = overlay.querySelector('.tm-control-sheet__options');
    activeSelect = select;
    heading.textContent = getLabel(select);
    list.replaceChildren();

    Array.from(select.children).forEach(child => {
      if (child.tagName === 'OPTGROUP') {
        const group = document.createElement('div');
        group.className = 'tm-control-sheet__group';
        group.textContent = child.label;
        list.appendChild(group);
        Array.from(child.children).forEach(option => addOption(option));
      } else if (child.tagName === 'OPTION') {
        addOption(child);
      }
    });
    function addOption(option) {
      if (option.hidden) return;
      const item = document.createElement('button');
      item.type = 'button';
      item.className = 'tm-control-sheet__option';
      item.setAttribute('role', 'option');
      item.setAttribute('aria-selected', String(option.value === select.value));
      item.disabled = option.disabled;
      item.textContent = option.textContent.trim() || '—';
      item.addEventListener('click', () => {
        if (option.disabled) return;
        select.value = option.value;
        select.dispatchEvent(new Event('input', { bubbles: true }));
        select.dispatchEvent(new Event('change', { bubbles: true }));
        updateTrigger(select);
        closeSheet();
      });
      list.appendChild(item);
    }

    previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    overlay.hidden = false;
    requestAnimationFrame(() => {
      overlay.classList.add('is-open');
      const selected = list.querySelector('[aria-selected="true"]:not(:disabled)');
      (selected || list.querySelector('button:not(:disabled)'))?.focus({ preventScroll: true });
    });
  };

  const enhanceSelect = select => {
    if (!select || select.dataset[SELECT_MARK] === 'true') return;
    if (!select.closest(PAGE_SELECTOR) || select.multiple || select.size > 1 ||
        select.closest('[aria-hidden="true"]')) return;
    select.dataset[SELECT_MARK] = 'true';
    select.classList.add('tm-native-select-source');
    select.setAttribute('aria-hidden', 'true');
    select.tabIndex = -1;

    const trigger = document.createElement('button');
    trigger.type = 'button';
    trigger.className = 'tm-native-select-trigger';
    trigger.setAttribute('aria-haspopup', 'dialog');
    trigger.addEventListener('click', event => {
      event.preventDefault();
      if (!select.disabled) openSheet(select);
    });
    select.insertAdjacentElement('afterend', trigger);
    select.addEventListener('change', () => updateTrigger(select));
    select.addEventListener('input', () => updateTrigger(select));
    updateTrigger(select);
  };

  const enhanceControls = scope => {
    const root = scope && scope.querySelectorAll ? scope : document;
    if (root.matches && root.matches('select')) enhanceSelect(root);
    root.querySelectorAll('select').forEach(enhanceSelect);
  };

  const start = () => {
    enhanceControls(document);
    const observer = new MutationObserver(records => {
      records.forEach(record => {
        if (record.type === 'attributes' && record.target.matches('select.tm-native-select-source')) updateTrigger(record.target);
        record.addedNodes.forEach(node => {
          if (node.nodeType === 1) enhanceControls(node);
        });
      });
    });
    observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['disabled'] });
    document.addEventListener('keydown', event => {
      if (event.key === 'Escape') closeSheet();
    });
    document.addEventListener('change', event => {
      if (event.target && event.target.matches('input[type="radio"]')) {
        // Native radio state remains authoritative; CSS reflects the checked state.
        event.target.closest('label')?.classList.toggle('tm-radio-selected', event.target.checked);
      }
    });
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
})();


/* Stage 4 — reusable, non-destructive loading placeholders.
   Existing app content and loading logic remain authoritative. */
(() => {
  'use strict';
  const MARK = 'tmSkeletonMounted';
  const makeSkeleton = (kind) => {
    const wrap = document.createElement('div');
    wrap.className = 'tm-loading-skeletons';
    wrap.dataset.kind = kind === 'media' ? 'media' : 'list';
    wrap.setAttribute('aria-hidden', 'true');
    const card = document.createElement('div');
    card.className = 'tm-skeleton-card';
    const avatar = document.createElement('span');
    avatar.className = 'tm-skeleton-avatar';
    const copy = document.createElement('span');
    copy.className = 'tm-skeleton-copy';
    ['tm-skeleton-line tm-skeleton-line--long','tm-skeleton-line tm-skeleton-line--medium','tm-skeleton-line tm-skeleton-line--short'].forEach(className => {
      const line = document.createElement('i');
      line.className = className;
      copy.appendChild(line);
    });
    const media = document.createElement('span');
    media.className = 'tm-skeleton-media';
    card.append(avatar, copy, media);
    wrap.appendChild(card);
    return wrap;
  };
  const show = (target, options = {}) => {
    if (typeof target === 'string') target = document.querySelector(target);
    if (!target || target.nodeType !== 1) return false;
    if (target.querySelector(':scope > .tm-loading-skeletons')) return true;
    const kind = options.kind === 'media' ? 'media' : 'list';
    const count = Math.max(1, Math.min(4, Number(options.count) || 2));
    const group = document.createElement('div');
    group.className = 'tm-loading-skeletons';
    group.dataset.kind = kind;
    group.setAttribute('aria-hidden', 'true');
    for (let i = 0; i < count; i++) {
      const item = makeSkeleton(kind).firstElementChild;
      group.appendChild(item);
    }
    target.appendChild(group);
    target.dataset[MARK] = 'true';
    return true;
  };
  const hide = target => {
    if (typeof target === 'string') target = document.querySelector(target);
    if (!target || target.nodeType !== 1) return false;
    target.querySelectorAll(':scope > .tm-loading-skeletons').forEach(node => node.remove());
    delete target.dataset[MARK];
    return true;
  };
  window.MatchLoading = Object.freeze({ show, hide });
  const sync = element => {
    if (!(element instanceof Element)) return;
    const busy = element.getAttribute('aria-busy') === 'true' || element.getAttribute('data-loading') === 'true';
    if (busy) {
      if (!element.querySelector(':scope > .tm-loading-skeletons')) {
        show(element, { kind: element.matches('[data-loading-kind="media"]') ? 'media' : 'list' });
      }
    } else if (element.dataset[MARK] === 'true') {
      hide(element);
    }
  };
  const start = () => {
    document.querySelectorAll('[aria-busy="true"],[data-loading="true"]').forEach(sync);
    const observer = new MutationObserver(records => {
      records.forEach(record => {
        if (record.type === 'attributes') sync(record.target);
        record.addedNodes.forEach(node => {
          if (node.nodeType !== 1) return;
          if (node.matches('[aria-busy],[data-loading]')) sync(node);
          node.querySelectorAll('[aria-busy],[data-loading]').forEach(sync);
        });
      });
    });
    observer.observe(document.body, {
      subtree: true,
      childList: true,
      attributes: true,
      attributeFilter: ['aria-busy','data-loading','data-loading-kind']
    });
  };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
})();
