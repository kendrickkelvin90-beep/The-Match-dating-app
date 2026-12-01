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


/* Stage 4 — attach skeletons only while the existing UI reports a real load.
   Existing data loaders remain authoritative and render into their original containers. */
(() => {
  'use strict';
  const definitions = [
    { id: 'conversationList', status: 'messagesStatus', pattern: /^loading your conversations/i, kind: 'conversation', count: 4 },
    { id: 'receivedLikesList', status: 'likesStatus', pattern: /^loading your likes/i, kind: 'like', count: 3 },
    { id: 'voiceCallHistoryList', status: 'voiceCallHistoryStatus', pattern: /^loading recent calls/i, kind: 'call', count: 3 },
    { id: 'eventsPublicList', status: null, pattern: /^loading events(?:…|\.\.\.)?$/i, kind: 'event', count: 2 }
  ];
  const textOf = node => (node && node.textContent || '').replace(/\s+/g, ' ').trim();
  const hasRealContent = (container, layer) => Array.from(container.children).some(child =>
    child !== layer && !child.classList.contains('hidden') &&
    !child.matches('[hidden]') && !child.classList.contains('tm-skeleton-loading-copy') &&
    !definition.pattern.test(textOf(child))
  );

  const block = (className, width) => {
    const node = document.createElement('span');
    node.className = 'tm-skeleton-block ' + className;
    if (width) node.style.width = width;
    node.setAttribute('aria-hidden', 'true');
    return node;
  };
  const createCard = kind => {
    const card = document.createElement('div');
    card.className = 'tm-skeleton-card';
    card.setAttribute('aria-hidden', 'true');
    if (kind === 'conversation' || kind === 'like' || kind === 'call') {
      card.classList.add('tm-skeleton-row');
      card.appendChild(block('tm-skeleton-avatar'));
      const lines = document.createElement('div');
      lines.className = 'tm-skeleton-lines';
      lines.append(block('tm-skeleton-line tm-skeleton-line--title'),
        block('tm-skeleton-line tm-skeleton-line--wide'),
        block('tm-skeleton-line tm-skeleton-line--short'));
      card.appendChild(lines);
      return card;
    }
    card.append(block('tm-skeleton-event-cover'));
    card.append(block('tm-skeleton-line tm-skeleton-line--title'),
      block('tm-skeleton-line tm-skeleton-line--wide'),
      block('tm-skeleton-line tm-skeleton-line--short'));
    const meta = document.createElement('div');
    meta.className = 'tm-skeleton-event-meta';
    meta.append(block('tm-skeleton-pill'), block('tm-skeleton-pill'));
    card.appendChild(meta);
    return card;
  };

  const setup = definition => {
    const container = document.getElementById(definition.id);
    if (!container || container.dataset.tmSkeletonReady === 'true') return;
    container.dataset.tmSkeletonReady = 'true';
    let layer = null;

    const isLoading = () => {
      if (definition.status) {
        const status = document.getElementById(definition.status);
        return definition.pattern.test(textOf(status));
      }
      return definition.pattern.test(textOf(container));
    };
    const showSkeleton = () => {
      if (layer || hasRealContent(container, null)) return;
      layer = document.createElement('div');
      layer.className = 'tm-skeleton-layer';
      layer.setAttribute('aria-hidden', 'true');
      for (let i = 0; i < definition.count; i++) layer.appendChild(createCard(definition.kind));
      container.appendChild(layer);
      if (!definition.status) {
        const copy = Array.from(container.children).find(child =>
          child !== layer && definition.pattern.test(textOf(child))
        );
        if (copy) {
          copy.classList.add('tm-skeleton-loading-copy');
          copy.hidden = true;
        }
      } else {
        const status = document.getElementById(definition.status);
        status?.classList.add('tm-skeleton-status');
        status?.setAttribute('data-tm-skeleton-active', 'true');
      }
    };
    const hideSkeleton = () => {
      if (layer && hasRealContent(container, layer)) {
        layer.remove();
        layer = null;
      }
      if (!isLoading()) {
        if (layer) { layer.remove(); layer = null; }
        const status = definition.status && document.getElementById(definition.status);
        status?.removeAttribute('data-tm-skeleton-active');
      }
    };
    const refresh = () => {
      if (isLoading() && !hasRealContent(container, layer)) showSkeleton();
      else hideSkeleton();
    };
    const observer = new MutationObserver(refresh);
    observer.observe(container, { childList: true, subtree: true, characterData: true });
    if (definition.status) {
      const status = document.getElementById(definition.status);
      if (status) observer.observe(status, { childList: true, subtree: true, characterData: true });
    }
    refresh();
  };

  const imageContainers = '#discover #profileList,#messages #conversationList,#likes #receivedLikesList,#nearbyPage #nearbyMembersList,#eventsPage #eventsPublicList,#callHistoryPage #voiceCallHistoryList';
  const markImage = img => {
    if (!(img instanceof HTMLImageElement) || img.dataset.tmImageSkeletonReady === 'true') return;
    img.dataset.tmImageSkeletonReady = 'true';
    if (img.complete && (img.currentSrc || img.getAttribute('src') || img.getAttribute('srcset'))) return;
    img.classList.add('tm-image-loading');
    const clear = () => img.classList.remove('tm-image-loading');
    img.addEventListener('load', clear, { once: true });
    img.addEventListener('error', clear, { once: true });
  };

  const start = () => {
    definitions.forEach(setup);
    document.querySelectorAll(imageContainers + ' img').forEach(markImage);
    const imageObserver = new MutationObserver(records => {
      records.forEach(record => {
        if (record.type === 'attributes') {
          const img = record.target;
          if (img instanceof HTMLImageElement && img.closest(imageContainers)) {
            delete img.dataset.tmImageSkeletonReady;
            markImage(img);
          }
          return;
        }
        record.addedNodes.forEach(node => {
          if (node.nodeType !== 1) return;
          if (node.matches && node.matches('img') && node.closest(imageContainers)) markImage(node);
          node.querySelectorAll && node.querySelectorAll('img').forEach(img => {
            if (img.closest(imageContainers)) markImage(img);
          });
        });
      });
    });
    imageObserver.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['src', 'srcset'] });
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
})();
