(function() {
  if (window.__t9Nav) return;

  var SELECTOR = 'a[href], button, input:not([type="hidden"]), textarea, select, [role="button"], [role="link"], [onclick], summary';
  var focusedEl = null;

  function vvOffX() { return (window.visualViewport && window.visualViewport.offsetLeft) || 0; }
  function vvOffY() { return (window.visualViewport && window.visualViewport.offsetTop) || 0; }
  function vvWidth() { return (window.visualViewport && window.visualViewport.width) || window.innerWidth || 225; }
  function vvHeight() { return (window.visualViewport && window.visualViewport.height) || window.innerHeight || 400; }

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

  function isFixedPositioned(el) {
    var cur = el;
    while (cur && cur !== document.body && cur !== document.documentElement) {
      var st = window.getComputedStyle ? window.getComputedStyle(cur) : null;
      if (st && st.position === 'fixed') return true;
      cur = cur.parentElement;
    }
    return false;
  }

  function serializeTarget(el, overrideCx, overrideCy, refCssX, refCssY) {
    if (!el) return JSON.stringify({ found: false, kind: 'none' });
    var fixed = isFixedPositioned(el);
    var ox = vvOffX();
    var oy = vvOffY();
    var sx = fixed ? -ox : (window.scrollX || (document.documentElement ? document.documentElement.scrollLeft : 0) || 0);
    var sy = fixed ? -oy : (window.scrollY || (document.documentElement ? document.documentElement.scrollTop : 0) || 0);
    var segs = getElementRects(el);
    var b = el.getBoundingClientRect();
    var left = b.left + sx;
    var top = b.top + sy;
    var right = b.right + sx;
    var bottom = b.bottom + sy;

    var rectsOut = [];
    for (var i = 0; i < segs.length; i++) {
      var s = segs[i];
      rectsOut.push([s.left + sx, s.top + sy, s.right + sx, s.bottom + sy]);
    }
    if (rectsOut.length === 0) {
      rectsOut.push([left, top, right, bottom]);
    }

    var cx, cy;
    if (typeof overrideCx === 'number' && typeof overrideCy === 'number') {
      cx = fixed ? overrideCx : (overrideCx + ox + sx);
      cy = fixed ? overrideCy : (overrideCy + oy + sy);
    } else {
      var refLX = (typeof refCssX === 'number') ? (refCssX + ox) : undefined;
      var refLY = (typeof refCssY === 'number') ? (refCssY + oy) : undefined;
      var chosen = pickBestRect(segs, refLX, refLY) || b;
      cx = ((chosen.left + chosen.right) / 2) + sx;
      cy = ((chosen.top + chosen.bottom) / 2) + sy;
    }

    return JSON.stringify({
      found: true,
      fixed: fixed,
      docCoords: !fixed,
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

  /**
   * Exact point hit-test at (cssX, cssY) with zero snapping — used on-demand for Pointer context menu.
   */
  function hitTestPoint(cssX, cssY) {
    var ox = vvOffX();
    var oy = vvOffY();
    var direct = document.elementFromPoint(cssX + ox, cssY + oy);
    if (!direct) return JSON.stringify({ found: false, kind: 'none' });
    var cur = direct;
    while (cur && cur !== document.body && cur !== document.documentElement) {
      if (cur.matches && cur.matches(SELECTOR) && isVisible(cur)) {
        return serializeTarget(cur, cssX, cssY);
      }
      cur = cur.parentElement;
    }
    if (direct.tagName && direct.tagName.toLowerCase() === 'img' && direct.src) {
      return serializeTarget(direct, cssX, cssY);
    }
    return JSON.stringify({ found: false, kind: 'none' });
  }

  function clearFocusRing() {
    focusedEl = null;
  }

  function setFocused(el) {
    focusedEl = el;
    if (focusedEl) {
      return serializeTarget(focusedEl);
    }
    return JSON.stringify({ found: false, kind: 'none' });
  }

  function pickFirstInViewport(els, fromBottom) {
    var ox = vvOffX();
    var oy = vvOffY();
    var vw = vvWidth();
    var vh = vvHeight();
    if (fromBottom) {
      for (var k = els.length - 1; k >= 0; k--) {
        var rb = els[k].getBoundingClientRect();
        var l = rb.left - ox, t = rb.top - oy, r = rb.right - ox, b = rb.bottom - oy;
        if (b > 4 && t < vh - 4 && r > 2 && l < vw - 2 && isNotOccluded(els[k], rb)) {
          return els[k];
        }
      }
    } else {
      for (var i = 0; i < els.length; i++) {
        var rt = els[i].getBoundingClientRect();
        var l2 = rt.left - ox, t2 = rt.top - oy, r2 = rt.right - ox, b2 = rt.bottom - oy;
        if (b2 > 4 && t2 < vh - 4 && r2 > 2 && l2 < vw - 2 && isNotOccluded(els[i], rt)) {
          return els[i];
        }
      }
    }
    return null;
  }

  function pickInView(fromBottom) {
    var els = getInteractiveElements();
    var picked = pickFirstInViewport(els, !!fromBottom);
    if (picked) return setFocused(picked);
    focusedEl = null;
    return JSON.stringify({ found: false, kind: 'none' });
  }

  function moveFocus(dir) {
    var els = getInteractiveElements();
    var ox = vvOffX();
    var oy = vvOffY();
    var vh = vvHeight();
    var vw = vvWidth();

    if (!focusedEl || !document.contains(focusedEl) || !isVisible(focusedEl)) {
      var first = pickFirstInViewport(els, dir === 'up');
      if (first) return setFocused(first);
      return JSON.stringify({ found: false, kind: 'none' });
    }

    var curRect = focusedEl.getBoundingClientRect();
    // If current focused element was scrolled completely off-screen, pick one inside viewport first
    var curVisTop = curRect.top - oy;
    var curVisBot = curRect.bottom - oy;
    if (curVisBot < 0 || curVisTop > vh) {
      var rePicked = pickFirstInViewport(els, dir === 'up');
      if (rePicked) return setFocused(rePicked);
      focusedEl = null;
      return JSON.stringify({ found: false, kind: 'none' });
    }

    var cx = (curRect.left + curRect.right) / 2;
    var cy = (curRect.top + curRect.bottom) / 2;

    var bestEl = null;
    var bestScore = 1e12;

    for (var j = 0; j < els.length; j++) {
      var cand = els[j];
      if (cand === focusedEl) continue;
      var r = cand.getBoundingClientRect();
      var rVisTop = r.top - oy;
      var rVisBot = r.bottom - oy;
      var rVisLeft = r.left - ox;
      var rVisRight = r.right - ox;

      if (dir === 'left' || dir === 'right') {
        if (rVisBot < 0 || rVisTop > vh) continue;
      } else {
        if (rVisBot < -vh * 0.35 || rVisTop > vh * 1.35) continue;
      }

      var tx = (r.left + r.right) / 2;
      var ty = (r.top + r.bottom) / 2;
      var dx = tx - cx;
      var dy = ty - cy;

      var primary = 0;
      var ortho = 0;
      if (dir === 'down') {
        if (dy <= 2 || r.bottom <= curRect.bottom + 1) continue;
        primary = Math.max(0, r.top - curRect.bottom);
        if (primary === 0) primary = dy * 0.5;
        if (r.right < curRect.left) ortho = curRect.left - r.right;
        else if (r.left > curRect.right) ortho = r.left - curRect.right;
        else ortho = 0;
      } else if (dir === 'up') {
        if (dy >= -2 || r.top >= curRect.top - 1) continue;
        primary = Math.max(0, curRect.top - r.bottom);
        if (primary === 0) primary = (-dy) * 0.5;
        if (r.right < curRect.left) ortho = curRect.left - r.right;
        else if (r.left > curRect.right) ortho = r.left - curRect.right;
        else ortho = 0;
      } else if (dir === 'right') {
        // Only jump right to elements on roughly the same row; otherwise let native viewport pan right!
        if (dx <= 2 || r.right <= curRect.right + 1 || rVisLeft > vw * 1.25) continue;
        if (r.bottom < curRect.top) ortho = curRect.top - r.bottom;
        else if (r.top > curRect.bottom) ortho = r.top - curRect.bottom;
        else ortho = 0;
        if (ortho > 18) continue;
        primary = Math.max(0, r.left - curRect.right);
        if (primary === 0) primary = dx * 0.5;
      } else if (dir === 'left') {
        // Only jump left to elements on roughly the same row; otherwise let native viewport pan left!
        if (dx >= -2 || r.left >= curRect.left - 1 || rVisRight < -vw * 0.25) continue;
        if (r.bottom < curRect.top) ortho = curRect.top - r.bottom;
        else if (r.top > curRect.bottom) ortho = r.top - curRect.bottom;
        else ortho = 0;
        if (ortho > 18) continue;
        primary = Math.max(0, curRect.left - r.right);
        if (primary === 0) primary = (-dx) * 0.5;
      }

      var tieBreak = (dir === 'up' || dir === 'down') ? Math.abs(dx) * 0.08 : Math.abs(dy) * 0.08;
      var score = primary + ortho * 2.5 + tieBreak;
      if (score < bestScore && isNotOccluded(cand, r)) {
        bestScore = score;
        bestEl = cand;
      }
    }

    if (bestEl) {
      return setFocused(bestEl);
    }

    // No suitable focus target in this direction — Kotlin will scroll the WebView viewport natively!
    return JSON.stringify({ found: false, kind: 'none' });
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
   * Single-Column View fallback:
   * Native WebView (`useWideViewPort=false` + `LayoutAlgorithm.TEXT_AUTOSIZING`) handles responsive
   * sites with zero DOM mutation. Only inject CSS reflow when actual horizontal overflow exists.
   */
  function setSingleColumn(enabled) {
    var existing = document.getElementById('__t9_single_col_style');
    if (!enabled) {
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
      return;
    }
    if (existing) return;
    var vw = window.innerWidth || (document.documentElement ? document.documentElement.clientWidth : 0) || 225;
    var sw = Math.max(
      document.documentElement ? document.documentElement.scrollWidth : 0,
      document.body ? document.body.scrollWidth : 0
    );
    if (sw <= vw + 4) {
      return;
    }
    var head = document.head || document.documentElement;
    if (!head) return;
    var vp = document.querySelector('meta[name="viewport"]');
    if (!vp) {
      vp = document.createElement('meta');
      vp.name = 'viewport';
      vp.content = 'width=device-width, initial-scale=1.0';
      head.appendChild(vp);
    } else if (vp.content && vp.content.indexOf('device-width') === -1) {
      vp.content = 'width=device-width, initial-scale=1.0';
    }
    var st = document.createElement('style');
    st.id = '__t9_single_col_style';
    st.textContent =
      'html, body { max-width: 100% !important; margin-left: 0 !important; margin-right: 0 !important; padding-left: 0 !important; padding-right: 0 !important; } ' +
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

  window.__t9Nav = {
    hitTestPoint: hitTestPoint,
    moveFocus: moveFocus,
    pickInView: pickInView,
    getFocusedTarget: getFocusedTarget,
    clearFocusRing: clearFocusRing,
    setNightMode: setNightMode,
    setSingleColumn: setSingleColumn
  };
})();
