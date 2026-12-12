(function() {
  if (window.__t9Nav) return;

  var SELECTOR = 'a[href], button, input:not([type="hidden"]), textarea, select, [role="button"], [role="link"], [onclick], summary';
  var focusedEl = null;

  function vvOffX() { return (window.visualViewport && window.visualViewport.offsetLeft) || 0; }
  function vvOffY() { return (window.visualViewport && window.visualViewport.offsetTop) || 0; }
  function vvWidth() { return (window.visualViewport && window.visualViewport.width) || window.innerWidth || 225; }
  function vvHeight() { return (window.visualViewport && window.visualViewport.height) || window.innerHeight || 400; }

  function ensureStyle() {
    if (document.getElementById('__t9_nav_style')) return;
    var st = document.createElement('style');
    st.id = '__t9_nav_style';
    st.textContent = '.__t9_focused { outline: 2px solid #FF6A00 !important; outline-offset: 1px !important; box-shadow: 0 0 0 1px #FFFFFF, 0 0 0 3px #FF6A00 !important; background-color: rgba(255, 106, 0, 0.16) !important; }';
    (document.head || document.documentElement).appendChild(st);
  }

  function isVisible(el) {
    if (!el || el.disabled) return false;
    var style = window.getComputedStyle(el);
    if (!style || style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return false;
    var r = el.getBoundingClientRect();
    return r.width > 2 && r.height > 2;
  }

  function isNotOccluded(el, r) {
    var vh = window.innerHeight || 400;
    var vw = window.innerWidth || 225;
    var cx = Math.max(1, Math.min(vw - 2, (r.left + r.right) / 2));
    var cy = Math.max(1, Math.min(vh - 2, (r.top + r.bottom) / 2));
    var hit = document.elementFromPoint(cx, cy);
    if (!hit) return true;
    return hit === el || el.contains(hit) || hit.contains(el);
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

  function resolveHref(el) {
    var cur = el;
    while (cur && cur !== document.body && cur !== document.documentElement) {
      if (cur.tagName && cur.tagName.toLowerCase() === 'a' && cur.href) {
        return String(cur.href);
      }
      cur = cur.parentElement;
    }
    return '';
  }

  function resolveImgSrc(el) {
    if (!el) return '';
    if (el.tagName && el.tagName.toLowerCase() === 'img' && el.src) {
      return String(el.src);
    }
    if (el.querySelector) {
      var img = el.querySelector('img[src]');
      if (img && img.src) return String(img.src);
    }
    return '';
  }

  function resolveLabel(el) {
    if (!el) return '';
    var txt = (el.innerText || el.textContent || el.getAttribute('aria-label') || el.getAttribute('title') || el.getAttribute('alt') || '').replace(/\s+/g, ' ').trim();
    return txt.length > 64 ? txt.substring(0, 64) : txt;
  }

  function getElementRects(el) {
    var raw = [];
    if (el && el.getClientRects) {
      var list = el.getClientRects();
      for (var i = 0; i < list.length; i++) {
        var r = list[i];
        if (r.width > 2 && r.height > 2) {
          raw.push({ left: r.left, top: r.top, right: r.right, bottom: r.bottom });
        }
      }
    }
    if (raw.length === 0) {
      var b = el.getBoundingClientRect();
      if (b.width > 2 && b.height > 2) {
        return [{ left: b.left, top: b.top, right: b.right, bottom: b.bottom }];
      }
      return [];
    }
    if (raw.length === 1) return raw;

    // Sort top-to-bottom, left-to-right and merge same-line adjacent/overlapping spans
    raw.sort(function(a, b) {
      return Math.abs(a.top - b.top) <= 4 ? (a.left - b.left) : (a.top - b.top);
    });
    var merged = [raw[0]];
    for (var j = 1; j < raw.length; j++) {
      var prev = merged[merged.length - 1];
      var cur = raw[j];
      var sameLine = Math.abs(cur.top - prev.top) <= 5 && Math.abs(cur.bottom - prev.bottom) <= 5;
      if (sameLine && cur.left <= prev.right + 4) {
        if (cur.right > prev.right) prev.right = cur.right;
        if (cur.top < prev.top) prev.top = cur.top;
        if (cur.bottom > prev.bottom) prev.bottom = cur.bottom;
      } else {
        merged.push(cur);
      }
    }
    return merged.length > 8 ? merged.slice(0, 8) : merged;
  }

  function pickBestRect(rects, refLayoutX, refLayoutY) {
    if (!rects || rects.length === 0) return null;
    if (rects.length === 1) return rects[0];
    if (typeof refLayoutX === 'number' && typeof refLayoutY === 'number') {
      var best = rects[0];
      var bestDist = 1e12;
      for (var i = 0; i < rects.length; i++) {
        var r = rects[i];
        var nx = Math.max(r.left, Math.min(refLayoutX, r.right));
        var ny = Math.max(r.top, Math.min(refLayoutY, r.bottom));
        var dx = refLayoutX - nx;
        var dy = refLayoutY - ny;
        var d = dx * dx + dy * dy;
        if (d < bestDist) {
          bestDist = d;
          best = r;
        }
      }
      return best;
    }
    var largest = rects[0];
    var maxArea = 0;
    for (var k = 0; k < rects.length; k++) {
      var rk = rects[k];
      var area = (rk.right - rk.left) * (rk.bottom - rk.top);
      if (area > maxArea) {
        maxArea = area;
        largest = rk;
      }
    }
    return largest;
  }

  function serializeTarget(el, overrideCx, overrideCy, refCssX, refCssY) {
    if (!el) return JSON.stringify({ found: false, kind: 'none' });
    var ox = vvOffX();
    var oy = vvOffY();
    var segs = getElementRects(el);
    var b = el.getBoundingClientRect();
    var left = b.left - ox;
    var top = b.top - oy;
    var right = b.right - ox;
    var bottom = b.bottom - oy;

    var rectsOut = [];
    for (var i = 0; i < segs.length; i++) {
      var s = segs[i];
      rectsOut.push([s.left - ox, s.top - oy, s.right - ox, s.bottom - oy]);
    }
    if (rectsOut.length === 0) {
      rectsOut.push([left, top, right, bottom]);
    }

    var cx, cy;
    if (typeof overrideCx === 'number' && typeof overrideCy === 'number') {
      cx = overrideCx;
      cy = overrideCy;
    } else {
      var refLX = (typeof refCssX === 'number') ? (refCssX + ox) : undefined;
      var refLY = (typeof refCssY === 'number') ? (refCssY + oy) : undefined;
      var chosen = pickBestRect(segs, refLX, refLY) || b;
      cx = ((chosen.left + chosen.right) / 2) - ox;
      cy = ((chosen.top + chosen.bottom) / 2) - oy;
    }

    return JSON.stringify({
      found: true,
      kind: elementKind(el),
      href: resolveHref(el),
      text: resolveLabel(el),
      imgSrc: resolveImgSrc(el),
      left: left,
      top: top,
      right: right,
      bottom: bottom,
      cx: cx,
      cy: cy,
      rects: rectsOut
    });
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
    var ox = vvOffX();
    var oy = vvOffY();
    var layoutX = cssX + ox;
    var layoutY = cssY + oy;
    var direct = document.elementFromPoint(layoutX, layoutY);
    if (direct) {
      var cur = direct;
      while (cur && cur !== document.body && cur !== document.documentElement) {
        if (cur.matches && cur.matches(SELECTOR) && isVisible(cur)) {
          var segs = getElementRects(cur);
          var dr = pickBestRect(segs, layoutX, layoutY) || cur.getBoundingClientRect();
          var cx = Math.max(dr.left - ox + 2, Math.min(dr.right - ox - 2, cssX));
          var cy = Math.max(dr.top - oy + 2, Math.min(dr.bottom - oy - 2, cssY));
          return serializeTarget(cur, cx, cy);
        }
        cur = cur.parentElement;
      }
      if (direct.tagName && direct.tagName.toLowerCase() === 'img' && direct.src) {
        return serializeTarget(direct, cssX, cssY);
      }
    }

    var els = getInteractiveElements();
    var best = null;
    var bestDist = r;
    var vw = vvWidth();
    var vh = vvHeight();
    for (var i = 0; i < els.length; i++) {
      var segsI = getElementRects(els[i]);
      for (var sIdx = 0; sIdx < segsI.length; sIdx++) {
        var rect = segsI[sIdx];
        var rl = rect.left - ox, rt = rect.top - oy, rr = rect.right - ox, rb = rect.bottom - oy;
        if (rb < 0 || rt > vh || rr < 0 || rl > vw) {
          continue;
        }
        var nx = Math.max(rl, Math.min(cssX, rr));
        var ny = Math.max(rt, Math.min(cssY, rb));
        var dx = cssX - nx;
        var dy = cssY - ny;
        var dist = Math.sqrt(dx * dx + dy * dy);
        if (dist < bestDist) {
          bestDist = dist;
          best = els[i];
        }
      }
    }

    if (!best) return JSON.stringify({ found: false, kind: 'none' });
    return serializeTarget(best, undefined, undefined, cssX, cssY);
  }

  /**
   * Smart tap-jump for Hybrid Virtual Pointer:
   * finds the next interactive element in `dir` within the visible viewport.
   */
  function findDirectionalTarget(cssX, cssY, dir) {
    var els = getInteractiveElements();
    var ox = vvOffX();
    var oy = vvOffY();
    var vh = vvHeight();
    var vw = vvWidth();

    var currentEl = null;
    var direct = document.elementFromPoint(cssX + ox, cssY + oy);
    while (direct && direct !== document.body && direct !== document.documentElement) {
      if (direct.matches && direct.matches(SELECTOR)) {
        currentEl = direct;
        break;
      }
      direct = direct.parentElement;
    }

    var bestEl = null;
    var bestScore = 1e12;

    for (var i = 0; i < els.length; i++) {
      var cand = els[i];
      if (cand === currentEl) continue;
      var segsC = getElementRects(cand);
      var r = pickBestRect(segsC, cssX + ox, cssY + oy);
      if (!r) continue;
      var rl = r.left - ox, rt = r.top - oy, rr = r.right - ox, rb = r.bottom - oy;
      if (rb <= 2 || rt >= vh - 2 || rr <= 2 || rl >= vw - 2) continue;

      var tx = (rl + rr) / 2;
      var ty = (rt + rb) / 2;
      var dx = tx - cssX;
      var dy = ty - cssY;

      var primary = 0;
      var ortho = 0;
      if (dir === 'down') {
        if (dy <= 4) continue;
        primary = dy;
        ortho = Math.abs(dx);
      } else if (dir === 'up') {
        if (dy >= -4) continue;
        primary = -dy;
        ortho = Math.abs(dx);
      } else if (dir === 'right') {
        if (dx <= 4) continue;
        primary = dx;
        ortho = Math.abs(dy);
      } else if (dir === 'left') {
        if (dx >= -4) continue;
        primary = -dx;
        ortho = Math.abs(dy);
      }

      var score = primary + ortho * 2.2;
      if (score < bestScore && isNotOccluded(cand, r)) {
        bestScore = score;
        bestEl = cand;
      }
    }

    if (!bestEl) return JSON.stringify({ found: false, kind: 'none' });
    return serializeTarget(bestEl, undefined, undefined, cssX, cssY);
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
      return serializeTarget(focusedEl);
    }
    return JSON.stringify({ found: false, kind: 'none' });
  }

  function pickFirstInViewport(els, fromBottom) {
    var vh = window.innerHeight || 400;
    var vw = window.innerWidth || 225;
    if (fromBottom) {
      for (var k = els.length - 1; k >= 0; k--) {
        var rb = els[k].getBoundingClientRect();
        if (rb.bottom > 4 && rb.top < vh - 4 && rb.right > 2 && rb.left < vw - 2 && isNotOccluded(els[k], rb)) {
          return els[k];
        }
      }
    } else {
      for (var i = 0; i < els.length; i++) {
        var rt = els[i].getBoundingClientRect();
        if (rt.bottom > 4 && rt.top < vh - 4 && rt.right > 2 && rt.left < vw - 2 && isNotOccluded(els[i], rt)) {
          return els[i];
        }
      }
    }
    return null;
  }

  function moveFocus(dir) {
    ensureStyle();
    var els = getInteractiveElements();
    var vh = window.innerHeight || 400;
    var vw = window.innerWidth || 225;

    if (!focusedEl || !document.contains(focusedEl) || !isVisible(focusedEl)) {
      var first = pickFirstInViewport(els, dir === 'up');
      if (first) return setFocused(first);
      window.scrollBy(0, dir === 'up' ? -Math.round(vh * 0.45) : Math.round(vh * 0.45));
      var afterFirst = pickFirstInViewport(getInteractiveElements(), dir === 'up');
      return afterFirst ? setFocused(afterFirst) : JSON.stringify({ found: false, kind: 'none' });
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
      if (r.bottom < -vh * 0.4 || r.top > vh * 1.4) continue;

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
      if (score < bestScore && isNotOccluded(cand, r)) {
        bestScore = score;
        bestEl = cand;
      }
    }

    if (bestEl) {
      return setFocused(bestEl);
    }

    // Scroll and auto-focus newly visible candidate if available
    var stepY = Math.round(vh * 0.48);
    var stepX = Math.round(vw * 0.35);
    if (dir === 'down') window.scrollBy(0, stepY);
    else if (dir === 'up') window.scrollBy(0, -stepY);
    else if (dir === 'right') window.scrollBy(stepX, 0);
    else if (dir === 'left') window.scrollBy(-stepX, 0);

    var curAfter = focusedEl.getBoundingClientRect();
    if (curAfter.bottom < 0 || curAfter.top > vh) {
      var nextInView = pickFirstInViewport(getInteractiveElements(), dir === 'up');
      if (nextInView) return setFocused(nextInView);
    }
    return serializeTarget(focusedEl);
  }

  function activateFocused() {
    if (!focusedEl || !document.contains(focusedEl)) {
      return JSON.stringify({ found: false, kind: 'none' });
    }
    var kind = elementKind(focusedEl);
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
    return serializeTarget(focusedEl);
  }

  function getFocusedTarget() {
    if (!focusedEl || !document.contains(focusedEl) || !isVisible(focusedEl)) {
      return JSON.stringify({ found: false, kind: 'none' });
    }
    return serializeTarget(focusedEl);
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

  /**
   * Opera Mini 8 style Single-Column View:
   * Forces wide desktop layouts, tables, and long links to wrap cleanly inside narrow T9 screens
   * with zero horizontal clipping.
   */
  function setSingleColumn(enabled) {
    var existing = document.getElementById('__t9_single_col_style');
    if (!enabled) {
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
      return;
    }
    var head = document.head || document.documentElement;
    if (head) {
      var vp = document.querySelector('meta[name="viewport"]');
      if (!vp) {
        vp = document.createElement('meta');
        vp.name = 'viewport';
        vp.content = 'width=device-width, initial-scale=1.0';
        head.appendChild(vp);
      } else if (vp.content && vp.content.indexOf('device-width') === -1) {
        vp.content = 'width=device-width, initial-scale=1.0';
      }
    }
    if (existing) return;
    var st = document.createElement('style');
    st.id = '__t9_single_col_style';
    st.textContent =
      'html, body { width: 100% !important; max-width: 100% !important; margin-left: 0 !important; margin-right: 0 !important; padding-left: 0 !important; padding-right: 0 !important; overflow-x: hidden !important; } ' +
      '* { min-width: 0 !important; box-sizing: border-box !important; } ' +
      'body, div, section, article, main, header, footer, nav, p, li, h1, h2, h3, h4, h5, h6, blockquote, center { ' +
      '  max-width: 100% !important; overflow-wrap: break-word !important; word-wrap: break-word !important; ' +
      '} ' +
      'table { width: 100% !important; max-width: 100% !important; } ' +
      'td, th { width: auto !important; white-space: normal !important; overflow-wrap: break-word !important; } ' +
      'a, span, font, b, strong, em, small { white-space: normal !important; overflow-wrap: break-word !important; } ' +
      'pre, code { white-space: pre-wrap !important; overflow-wrap: break-word !important; max-width: 100% !important; } ' +
      'img, video, iframe, canvas, svg { max-width: 100% !important; height: auto !important; }';
    head.appendChild(st);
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
    findDirectionalTarget: findDirectionalTarget,
    moveFocus: moveFocus,
    activateFocused: activateFocused,
    getFocusedTarget: getFocusedTarget,
    clearFocusRing: clearFocusRing,
    setNightMode: setNightMode,
    setSingleColumn: setSingleColumn,
    isEditing: isEditing
  };
})();
