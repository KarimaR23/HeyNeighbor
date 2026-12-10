/*
 * HeyNeighbor image cropper: move, zoom, rotate and crop a photo before it is uploaded.
 *
 * Add to any <input type="file">:
 *   data-crop="4:3"                 frame shape (width:height), e.g. "4:3" for listings, "1:1" for a profile picture
 *   data-crop-shape="circle"        optional: shows a round guide (the saved image is still square)
 *   data-crop-max="4"               optional: how many photos may be chosen (default 1)
 *   data-crop-preview="#selector"   optional: where small previews (with an Adjust button) are drawn
 *   data-crop-avatar="#selector"    optional: an <img> or element replaced by the cropped picture
 *
 * The cropped pictures replace the chosen files in the same input, so the form posts them as usual.
 * The server still checks every file.
 */
(function () {
  'use strict';

  var OUTPUT_LONG_SIDE = 1600;   // pixels on the longer side of the saved picture
  var QUALITY = 0.88;            // JPEG quality

  function ratioOf(text) {
    var p = String(text || '4:3').split(':');
    var w = parseFloat(p[0]), h = parseFloat(p[1]);
    return (w > 0 && h > 0) ? w / h : 4 / 3;
  }

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function loadImage(file) {
    return new Promise(function (resolve, reject) {
      var url = URL.createObjectURL(file);
      var img = new Image();
      img.onload = function () { resolve(img); };
      img.onerror = function () { URL.revokeObjectURL(url); reject(new Error('not an image')); };
      img.src = url;
    });
  }

  // ------------------------------------------------------------------ the crop window

  /** Opens the crop window for one image. Resolves with {state} when saved, or null when skipped. */
  function openCropper(img, opts, startState) {
    return new Promise(function (resolve) {
      var ratio = opts.ratio;
      var back = el('div', 'ic-back');
      var box = el('div', 'ic-box');
      box.setAttribute('role', 'dialog');
      box.setAttribute('aria-modal', 'true');
      box.setAttribute('aria-label', 'Adjust photo');

      var title = el('h2', 'ic-title', opts.title || 'Adjust photo');
      var hint = el('p', 'ic-hint', 'Drag to move. Use the slider or scroll to zoom.');
      var stage = el('div', 'ic-stage');
      var canvas = el('canvas', 'ic-canvas');
      canvas.tabIndex = 0;
      canvas.setAttribute('aria-label', 'Photo. Arrow keys move it, plus and minus zoom.');
      stage.appendChild(canvas);

      var controls = el('div', 'ic-controls');
      var zoomLabel = el('label', 'ic-zoom');
      var zoomOut = el('span', 'ic-zoom-icon', '\u2212');
      var zoom = el('input');
      zoom.type = 'range'; zoom.min = '1'; zoom.max = '4'; zoom.step = '0.01';
      zoom.setAttribute('aria-label', 'Zoom');
      var zoomIn = el('span', 'ic-zoom-icon', '+');
      zoomLabel.appendChild(zoomOut); zoomLabel.appendChild(zoom); zoomLabel.appendChild(zoomIn);
      var rotate = el('button', 'ic-btn ic-ghost', '\u21bb Rotate');
      rotate.type = 'button';
      var reset = el('button', 'ic-btn ic-ghost', 'Reset');
      reset.type = 'button';
      controls.appendChild(zoomLabel); controls.appendChild(rotate); controls.appendChild(reset);

      var actions = el('div', 'ic-actions');
      var skip = el('button', 'ic-btn ic-link', opts.skipLabel || 'Use original');
      skip.type = 'button';
      var save = el('button', 'ic-btn ic-primary', opts.saveLabel || 'Save photo');
      save.type = 'button';
      actions.appendChild(skip); actions.appendChild(save);

      box.appendChild(title); box.appendChild(hint); box.appendChild(stage);
      box.appendChild(controls); box.appendChild(actions);
      back.appendChild(box);
      document.body.appendChild(back);
      document.body.classList.add('ic-open');

      // frame size on screen
      var W = Math.min(560, window.innerWidth - 48);
      var H = W / ratio;
      var maxH = window.innerHeight - 280;
      if (H > maxH) { H = Math.max(160, maxH); W = H * ratio; }
      var dpr = window.devicePixelRatio || 1;
      canvas.width = Math.round(W * dpr); canvas.height = Math.round(H * dpr);
      canvas.style.width = W + 'px'; canvas.style.height = H + 'px';
      var ctx = canvas.getContext('2d');

      var s = startState ? { zoom: startState.zoom, x: startState.x, y: startState.y, rot: startState.rot }
                         : { zoom: 1, x: 0, y: 0, rot: 0 };   // x, y are fractions of the frame size

      function turned() { return s.rot % 180 !== 0; }
      function coverScale() {   // smallest scale where the photo fills the frame
        var iw = turned() ? img.naturalHeight : img.naturalWidth;
        var ih = turned() ? img.naturalWidth : img.naturalHeight;
        return Math.max(W / iw, H / ih);
      }
      function clamp() {
        var sc = coverScale() * s.zoom;
        var iw = (turned() ? img.naturalHeight : img.naturalWidth) * sc;
        var ih = (turned() ? img.naturalWidth : img.naturalHeight) * sc;
        var mx = Math.max(0, (iw - W) / 2) / W, my = Math.max(0, (ih - H) / 2) / H;
        s.x = Math.min(mx, Math.max(-mx, s.x));
        s.y = Math.min(my, Math.max(-my, s.y));
      }

      // draws the photo into a context whose frame is fw x fh
      function paint(c, fw, fh, guide) {
        var k = fw / W;
        c.save();
        c.fillStyle = '#ffffff';
        c.fillRect(0, 0, fw, fh);
        c.translate(fw / 2 + s.x * fw, fh / 2 + s.y * fh);
        c.rotate(s.rot * Math.PI / 180);
        var sc = coverScale() * s.zoom * k;
        c.imageSmoothingQuality = 'high';
        c.drawImage(img, -img.naturalWidth * sc / 2, -img.naturalHeight * sc / 2,
                    img.naturalWidth * sc, img.naturalHeight * sc);
        c.restore();
        if (guide) {
          c.save();
          if (opts.circle) {   // dim the corners outside the round guide
            c.fillStyle = 'rgba(17,17,17,.55)';
            c.beginPath();
            c.rect(0, 0, fw, fh);
            c.arc(fw / 2, fh / 2, Math.min(fw, fh) / 2 - 1, 0, Math.PI * 2, true);
            c.fill('evenodd');
            c.strokeStyle = 'rgba(255,255,255,.9)'; c.lineWidth = 2;
            c.beginPath(); c.arc(fw / 2, fh / 2, Math.min(fw, fh) / 2 - 1, 0, Math.PI * 2); c.stroke();
          } else {             // rule-of-thirds lines
            c.strokeStyle = 'rgba(255,255,255,.55)'; c.lineWidth = 1;
            for (var i = 1; i < 3; i++) {
              c.beginPath(); c.moveTo(fw * i / 3, 0); c.lineTo(fw * i / 3, fh); c.stroke();
              c.beginPath(); c.moveTo(0, fh * i / 3); c.lineTo(fw, fh * i / 3); c.stroke();
            }
          }
          c.restore();
        }
      }
      function draw() {
        clamp();
        zoom.value = String(s.zoom);
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
        paint(ctx, W, H, true);
      }

      // ---- move with mouse, finger or pen
      var drag = null;
      canvas.addEventListener('pointerdown', function (e) {
        drag = { px: e.clientX, py: e.clientY, x: s.x, y: s.y };
        canvas.setPointerCapture(e.pointerId);
        canvas.classList.add('ic-grabbing');
      });
      canvas.addEventListener('pointermove', function (e) {
        if (!drag) return;
        s.x = drag.x + (e.clientX - drag.px) / W;
        s.y = drag.y + (e.clientY - drag.py) / H;
        draw();
      });
      function endDrag() { drag = null; canvas.classList.remove('ic-grabbing'); }
      canvas.addEventListener('pointerup', endDrag);
      canvas.addEventListener('pointercancel', endDrag);

      // ---- zoom
      function setZoom(z) { s.zoom = Math.min(4, Math.max(1, z)); draw(); }
      zoom.addEventListener('input', function () { setZoom(parseFloat(zoom.value)); });
      canvas.addEventListener('wheel', function (e) {
        e.preventDefault();
        setZoom(s.zoom * (e.deltaY < 0 ? 1.08 : 1 / 1.08));
      }, { passive: false });

      // ---- keyboard
      canvas.addEventListener('keydown', function (e) {
        var step = 0.02;
        if (e.key === 'ArrowLeft') s.x -= step;
        else if (e.key === 'ArrowRight') s.x += step;
        else if (e.key === 'ArrowUp') s.y -= step;
        else if (e.key === 'ArrowDown') s.y += step;
        else if (e.key === '+' || e.key === '=') s.zoom = Math.min(4, s.zoom + 0.1);
        else if (e.key === '-') s.zoom = Math.max(1, s.zoom - 0.1);
        else return;
        e.preventDefault();
        draw();
      });

      rotate.addEventListener('click', function () { s.rot = (s.rot + 90) % 360; s.x = 0; s.y = 0; draw(); });
      reset.addEventListener('click', function () { s = { zoom: 1, x: 0, y: 0, rot: 0 }; draw(); });

      function close(result) {
        document.removeEventListener('keydown', onEsc);
        back.remove();
        document.body.classList.remove('ic-open');
        resolve(result);
      }
      function onEsc(e) { if (e.key === 'Escape') close(null); }
      document.addEventListener('keydown', onEsc);

      skip.addEventListener('click', function () { close(null); });
      save.addEventListener('click', function () {
        clamp();
        var ow, oh;
        if (ratio >= 1) { ow = OUTPUT_LONG_SIDE; oh = Math.round(OUTPUT_LONG_SIDE / ratio); }
        else { oh = OUTPUT_LONG_SIDE; ow = Math.round(OUTPUT_LONG_SIDE * ratio); }
        if (opts.outputSize) { ow = opts.outputSize; oh = Math.round(opts.outputSize / ratio); }
        var out = document.createElement('canvas');
        out.width = ow; out.height = oh;
        paint(out.getContext('2d'), ow, oh, false);
        save.disabled = true;
        out.toBlob(function (blob) {
          close(blob ? { blob: blob, state: { zoom: s.zoom, x: s.x, y: s.y, rot: s.rot } } : null);
        }, 'image/jpeg', QUALITY);
      });

      draw();
      canvas.focus();
    });
  }

  // ------------------------------------------------------------------ wiring a file input

  function setup(input) {
    var opts = {
      ratio: ratioOf(input.getAttribute('data-crop')),
      circle: input.getAttribute('data-crop-shape') === 'circle',
      max: parseInt(input.getAttribute('data-crop-max') || '1', 10) || 1,
      outputSize: input.getAttribute('data-crop-shape') === 'circle' ? 800 : 0
    };
    var preview = input.getAttribute('data-crop-preview') ? document.querySelector(input.getAttribute('data-crop-preview')) : null;
    var avatarSel = input.getAttribute('data-crop-avatar');
    var items = [];        // { original, image, state, result } in the order chosen
    var busy = false;

    function croppedName(file, i) {
      var base = (file.name || 'photo').replace(/\.[^.]+$/, '').replace(/[^\w\-]+/g, '-').slice(0, 40) || 'photo';
      return base + (items.length > 1 ? '-' + (i + 1) : '') + '.jpg';
    }

    // puts the cropped (or original) files back into the input so the form sends them
    function commit() {
      var dt = new DataTransfer();
      items.forEach(function (it, i) {
        dt.items.add(it.result ? new File([it.result], croppedName(it.original, i), { type: 'image/jpeg' }) : it.original);
      });
      busy = true;
      input.files = dt.files;
      busy = false;
      render();
    }

    function render() {
      if (avatarSel) {
        var target = document.querySelector(avatarSel);
        if (target && items[0]) {
          var url = URL.createObjectURL(items[0].result || items[0].original);
          var img = document.createElement('img');
          img.className = target.className;
          img.alt = '';
          img.src = url;
          img.id = target.id;
          target.replaceWith(img);
        }
      }
      if (!preview) return;
      preview.textContent = '';
      items.forEach(function (it, i) {
        var fig = el('figure', 'ic-thumb');
        var pic = el('img');
        pic.alt = '';
        pic.src = URL.createObjectURL(it.result || it.original);
        var bar = el('figcaption', 'ic-thumb-bar');
        var edit = el('button', 'ic-thumb-btn', '\u270e Adjust');
        edit.type = 'button';
        edit.setAttribute('aria-label', 'Adjust photo ' + (i + 1));
        edit.addEventListener('click', function () { adjust(i); });
        var del = el('button', 'ic-thumb-btn', '\u2715');
        del.type = 'button';
        del.setAttribute('aria-label', 'Remove photo ' + (i + 1));
        del.addEventListener('click', function () { items.splice(i, 1); commit(); });
        bar.appendChild(edit); bar.appendChild(del);
        fig.appendChild(pic); fig.appendChild(bar);
        if (i === 0 && items.length > 1) fig.appendChild(el('span', 'ic-cover', 'Cover'));
        preview.appendChild(fig);
      });
    }

    function adjust(i) {
      var it = items[i];
      return openCropper(it.image, {
        ratio: opts.ratio, circle: opts.circle, outputSize: opts.outputSize,
        title: items.length > 1 ? 'Adjust photo ' + (i + 1) + ' of ' + items.length : 'Adjust photo',
        skipLabel: it.result ? 'Cancel' : 'Use original'
      }, it.state).then(function (r) {
        if (r) { it.result = r.blob; it.state = r.state; }
        commit();
      });
    }

    input.addEventListener('change', function () {
      if (busy) return;
      var files = Array.prototype.slice.call(input.files || []);
      if (!files.length) return;
      if (files.length > opts.max) {
        alert('You can choose up to ' + opts.max + ' photos. The first ' + opts.max + ' will be used.');
        files = files.slice(0, opts.max);
      }
      // load every picture first, then crop them one by one
      Promise.all(files.map(function (f) {
        return loadImage(f).then(function (img) { return { original: f, image: img, state: null, result: null }; },
                                 function () { return { original: f, image: null, state: null, result: null }; });
      })).then(function (loaded) {
        items = loaded;
        var chain = Promise.resolve();
        items.forEach(function (it, i) {
          if (it.image) chain = chain.then(function () { return adjust(i); });
        });
        return chain.then(commit);
      });
    });
  }

  function init() {
    if (!window.DataTransfer || !window.URL || !HTMLCanvasElement.prototype.toBlob) return;   // old browser: plain upload
    try { new DataTransfer(); } catch (e) { return; }
    Array.prototype.forEach.call(document.querySelectorAll('input[type=file][data-crop]'), setup);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
