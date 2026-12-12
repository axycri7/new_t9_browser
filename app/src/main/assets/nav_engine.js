(function() {
  if (window.__t9Nav) return;

  var SELECTOR = 'a[href], button, input:not([type="hidden"]), textarea, select, [role="button"], [role="link"], [onclick], summary';
  var focusedEl = null;

  function ensureStyle() {
    if (document.getElementById('__t9_nav_style')) return;
    var st = document.createElement('style');
    st.id = '__t9_nav_style';
    st.textContent = '.__t9_focused { outline: 2px solid #FF6A00 !important; outline-offset: 1px !important; background-color: rgba(255, 106, 0, 0.16) !important; }';
    (document.head || document.documentElement).appendChild(st);
  }

  function isVisible(el) {
    if (!el || el.disabled) return false;
    var style = window.getComputedStyle(el);
    if (!style || style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return false;
    var r = el.getBoundingClientRect();
    return r.width > 2 && r.height > 2;
  }

  function elementKind(el) {
    if (!el) return 'none';
    var tag = (el.tagName || '').toLowerCase();
    if (tag === 'textarea' || el.isContentEditable) return 'input';
    if (tag === 'input') {
      var t = (el.type || 'text').toLowerCase();
      if (t === 'button' || t === 'submit' || t === 'reset' || t === 'checkbox' || t === 'radio') return 'button';
      return 'input';
    }
    if (tag === 'select') return 'input';
    if (tag === 'button') return 'button';
    return 'link';
  }

  function getInteractiveElements() {
    var list = document.querySelectorAll(SELECTOR);
    var res = [];
    for (var i = 0; i < list.length; i++) {
      var el = list[i];
      if (isVisible(el)) res.push(el);
    }
    return res;
  }

  function findSnap(cssX, cssY, radius) {
    var r = radius || 18;
    var direct = document.elementFromPoint(cssX, cssY);
    if (direct) {
      var cur = direct;
      while (cur && cur !== document.body && cur !== document.documentElement) {
        if (cur.matches && cur.matches(SELECTOR) && isVisible(cur)) {
          var dr = cur.getBoundingClientRect();
          return JSON.stringify({
            found: true,
            kind: elementKind(cur),
            left: dr.left,
            top: dr.top,
            right: dr.right,
            bottom: dr.bottom,
            cx: Math.max(dr.left + 2, Math.min(dr.right - 2, cssX)),
            cy: Math.max(dr.top + 2, Math.min(dr.bottom - 2, cssY))
          });
        }
        cur = cur.parentElement;
      }
    }

    var els = getInteractiveElements();
    var best = null;
    var bestDist = r;
    for (var i = 0; i < els.length; i++) {
      var rect = els[i].getBoundingClientRect();
      if (rect.bottom < 0 || rect.top > window.innerHeight || rect.right < 0 || rect.left > window.innerWidth) {
        continue;
      }
      var nx = Math.max(rect.left, Math.min(cssX, rect.right));
      var ny = Math.max(rect.top, Math.min(cssY, rect.bottom));
      var dx = cssX - nx;
      var dy = cssY - ny;
      var dist = Math.sqrt(dx * dx + dy * dy);
      if (dist < bestDist) {
        bestDist = dist;
        best = { el: els[i], rect: rect };
      }
    }

    if (!best) return JSON.stringify({ found: false, kind: 'none' });
    return JSON.stringify({
      found: true,
      kind: elementKind(best.el),
      left: best.rect.left,
      top: best.rect.top,
      right: best.rect.right,
      bottom: best.rect.bottom,
      cx: (best.rect.left + best.rect.right) / 2,
      cy: (best.rect.top + best.rect.bottom) / 2
    });
  }

  function clearFocusRing() {
    if (focusedEl) {
      focusedEl.classList.remove('__t9_focused');
      focusedEl = null;
    }
  }

  function setFocused(el) {
    ensureStyle();
    if (focusedEl && focusedEl !== el) {
      focusedEl.classList.remove('__t9_focused');
    }
    focusedEl = el;
    if (focusedEl) {
      focusedEl.classList.add('__t9_focused');
      if (focusedEl.scrollIntoView) {
        try {
          focusedEl.scrollIntoView({ block: 'nearest', inline: 'nearest' });
        } catch (e) {
          focusedEl.scrollIntoView(false);
        }
      }
      return elementKind(focusedEl);
    }
    return 'none';
  }

  function moveFocus(dir) {
    ensureStyle();
    var els = getInteractiveElements();
    var vh = window.innerHeight || 400;
    var vw = window.innerWidth || 225;

    if (!focusedEl || !document.contains(focusedEl) || !isVisible(focusedEl)) {
      var first = null;
      for (var i = 0; i < els.length; i++) {
        var r0 = els[i].getBoundingClientRect();
        if (r0.bottom > 0 && r0.top < vh) {
          first = els[i];
          break;
        }
      }
      if (first) return setFocused(first);
      window.scrollBy(0, dir === 'up' ? -Math.round(vh * 0.4) : Math.round(vh * 0.4));
      return 'none';
    }

    var curRect = focusedEl.getBoundingClientRect();
    var cx = (curRect.left + curRect.right) / 2;
    var cy = (curRect.top + curRect.bottom) / 2;

    var bestEl = null;
    var bestScore = 1e12;

    for (var j = 0; j < els.length; j++) {
      var cand = els[j];
      if (cand === focusedEl) continue;
      var r = cand.getBoundingClientRect();
      if (r.bottom < -vh * 0.5 || r.top > vh * 1.5) continue;

      var tx = (r.left + r.right) / 2;
      var ty = (r.top + r.bottom) / 2;
      var dx = tx - cx;
      var dy = ty - cy;

      var primary = 0;
      var ortho = 0;
      if (dir === 'down') {
        if (dy <= 2) continue;
        primary = dy;
        ortho = Math.abs(dx);
      } else if (dir === 'up') {
        if (dy >= -2) continue;
        primary = -dy;
        ortho = Math.abs(dx);
      } else if (dir === 'right') {
        if (dx <= 2) continue;
        primary = dx;
        ortho = Math.abs(dy);
      } else if (dir === 'left') {
        if (dx >= -2) continue;
        primary = -dx;
        ortho = Math.abs(dy);
      }

      var score = primary + ortho * 2.4;
      if (score < bestScore) {
        bestScore = score;
        bestEl = cand;
      }
    }

    if (bestEl) {
      return setFocused(bestEl);
    }

    var stepY = Math.round(vh * 0.45);
    var stepX = Math.round(vw * 0.35);
    if (dir === 'down') window.scrollBy(0, stepY);
    else if (dir === 'up') window.scrollBy(0, -stepY);
    else if (dir === 'right') window.scrollBy(stepX, 0);
    else if (dir === 'left') window.scrollBy(-stepX, 0);
    return elementKind(focusedEl);
  }

  function activateFocused() {
    if (!focusedEl || !document.contains(focusedEl)) {
      return JSON.stringify({ found: false, kind: 'none' });
    }
    var kind = elementKind(focusedEl);
    var r = focusedEl.getBoundingClientRect();
    var cx = (r.left + r.right) / 2;
    var cy = (r.top + r.bottom) / 2;
    if (kind !== 'input') {
      try {
        focusedEl.focus();
        focusedEl.click();
      } catch (e) {}
    } else {
      try {
        focusedEl.focus();
      } catch (e) {}
    }
    return JSON.stringify({
      found: true,
      kind: kind,
      cx: cx,
      cy: cy
    });
  }

  function setNightMode(enabled) {
    var existing = document.getElementById('__t9_night_style');
    if (!enabled) {
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
      return;
    }
    if (existing) return;
    var st = document.createElement('style');
    st.id = '__t9_night_style';
    st.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background: #111 !important; } ' +
      'img, video, picture, canvas, svg { filter: invert(1) hue-rotate(180deg) !important; }';
    (document.head || document.documentElement).appendChild(st);
  }

  function isEditing() {
    var ae = document.activeElement;
    if (!ae) return false;
    var tag = (ae.tagName || '').toLowerCase();
    if (tag === 'textarea' || ae.isContentEditable) return true;
    if (tag === 'input') {
      var t = (ae.type || 'text').toLowerCase();
      return t !== 'button' && t !== 'submit' && t !== 'reset' && t !== 'checkbox' && t !== 'radio';
    }
    return false;
  }

  function notifyEditing() {
    if (window.T9Bridge && window.T9Bridge.onEditingChanged) {
      window.T9Bridge.onEditingChanged(isEditing());
    }
  }

  document.addEventListener('focusin', notifyEditing, true);
  document.addEventListener('focusout', function() { setTimeout(notifyEditing, 50); }, true);

  window.__t9Nav = {
    findSnap: findSnap,
    moveFocus: moveFocus,
    activateFocused: activateFocused,
    clearFocusRing: clearFocusRing,
    setNightMode: setNightMode,
    isEditing: isEditing
  };
})();
