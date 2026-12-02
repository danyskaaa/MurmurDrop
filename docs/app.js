/* MurmurDrop live demo: the floating overlay, drawn on a canvas over a chat screen.
   Geometry mirrors the app (scaled ~0.8): ✓ on the anchor, a timer strip over a dot-matrix field,
   Cancel ✕ beyond it, three separate pieces. A drag folds them into a line between two dots and
   springs to the nearest edge on release. Speech is simulated; nothing leaves the page. */
(() => {
  "use strict";

  const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  // ---------- Geometry (CSS px) ----------
  const G = {
    inset: 30, // circle center from the docked edge
    dot: 14, mic: 45, confirm: 38, cancel: 29, gap: 5,
    stripH: 16, vizW: 77, vizH: 84, line: 3, dragDot: 10,
  };
  G.stripStart = G.confirm / 2 + G.gap;
  G.vizCenter = G.stripStart + G.vizW / 2;
  G.cancelCenter = G.stripStart + G.vizW + G.gap + G.cancel / 2;

  const COLORS = {
    accent: "#4C8DF6", accentDeep: "#0B57D0", strip: "rgba(28,28,34,0.9)", stripSolid: "#1C1C22",
    band: "rgba(11,11,18,1)", white: "#FFFFFF",
  };

  // ---------- Elements ----------
  const screen = document.getElementById("screen");
  const canvas = document.getElementById("overlay");
  const ctx = canvas.getContext("2d");
  const field = document.getElementById("field");
  const fieldText = document.getElementById("field-text");
  const send = document.getElementById("send");
  const chat = document.getElementById("chat");
  const hMain = document.getElementById("h-main");
  const hCancel = document.getElementById("h-cancel");
  const hViz = document.getElementById("h-viz");
  const hint = document.getElementById("hint");
  const rawOut = document.getElementById("raw");
  const cleanOut = document.getElementById("clean");
  const loudBtn = document.getElementById("loud");
  const resetBtn = document.getElementById("reset");
  const recordBtn = document.getElementById("record");
  const confirmBtn = document.getElementById("confirm");
  const morphBtn = document.getElementById("morph");

  const W = 320, H = 660;

  // ---------- Springs ----------
  class Spring {
    constructor(value, stiffness = 400, damping = 0.8) {
      this.v = value; this.t = value; this.vel = 0; this.k = stiffness; this.z = damping;
    }
    to(target, stiffness, damping) {
      this.t = target;
      if (stiffness) this.k = stiffness;
      if (damping) this.z = damping;
    }
    snap(value) { this.v = this.t = value; this.vel = 0; }
    step(dt) {
      if (reduceMotion) { this.v = this.t; this.vel = 0; return; }
      const c = 2 * this.z * Math.sqrt(this.k);
      let rest = dt;
      while (rest > 0) {
        const h = Math.min(rest, 0.004);
        this.vel += (-this.k * (this.v - this.t) - c * this.vel) * h;
        this.v += this.vel * h;
        rest -= h;
      }
    }
  }
  const later = (ms, fn) => timers.push(setTimeout(fn, reduceMotion ? 0 : ms));
  let timers = [];
  const clearTimers = () => { timers.forEach(clearTimeout); timers = []; };

  const A = {
    size: new Spring(G.dot, 480, 0.86),
    flow: new Spring(0, 260, 0.6),
    knob: new Spring(0, 520, 1),
    timer: new Spring(0, 520, 1),
    panel: new Spring(0, 320, 1),
    merge: new Spring(0, 520, 0.82),
    dir: new Spring(1, 300, 0.8),
    x: new Spring(W - G.inset, 400, 0.5),
    y: new Spring(H * 0.56, 400, 0.5),
    pill: new Spring(0, 480, 0.86),
    level: new Spring(0, 900, 0.9),
  };

  // ---------- State ----------
  const S = {
    focused: false,
    mode: "idle", // idle | recording | processing | message
    dockedRight: true,
    dragging: false,
    loudNext: false,
    startedAt: 0,
    words: [], // { text, loud }
    message: "",
    injected: "",
  };

  // Simulated speech: a short voice note with a filler at the start.
  const SCRIPT = ["um", "so", "can", "we", "move", "the", "standup", "to", "ten", "tomorrow", "I'm", "stuck", "in", "traffic"];
  const SYLLABLES = { standup: 2, tomorrow: 3, traffic: 2 };
  let speech = null; // { t0, schedule: [{word, start, end, syllables, loud}], next }

  function buildSpeech(now) {
    const schedule = [];
    let t = 0.35;
    for (const word of SCRIPT) {
      const syl = SYLLABLES[word] || 1;
      const dur = 0.17 * syl + 0.08;
      schedule.push({ word, start: t, end: t + dur, syllables: syl, loud: false });
      t += dur + (word === "tomorrow" ? 0.45 : 0.07);
    }
    return { t0: now, schedule, next: 0, length: t + 0.6 };
  }

  // Level 0..1 at time t: one bump per syllable, quiet between words (the app's noise gate).
  function speechLevel(now) {
    if (!speech) return 0;
    const t = (now - speech.t0) / 1000;
    let level = 0;
    for (const w of speech.schedule) {
      if (t < w.start - 0.05 || t > w.end + 0.05) continue;
      const span = (w.end - w.start) / w.syllables;
      const i = Math.min(w.syllables - 1, Math.floor((t - w.start) / span));
      const local = (t - w.start - i * span) / span;
      const bump = Math.sin(Math.PI * Math.min(1, Math.max(0, local)));
      const peak = w.loud ? 1 : 0.55 + 0.12 * ((i + w.word.length) % 3);
      level = Math.max(level, bump * peak);
    }
    return level;
  }

  function advanceSpeech(now) {
    if (!speech) return;
    const t = (now - speech.t0) / 1000;
    while (speech.next < speech.schedule.length && speech.schedule[speech.next].start <= t) {
      const w = speech.schedule[speech.next];
      // A loud request applies to the next real word (fillers get cleaned away anyway).
      if (S.loudNext && !["um", "uh", "so", "like"].includes(w.word)) { w.loud = true; S.loudNext = false; setLoud(false); }
      S.words.push({ text: w.word, loud: w.loud });
      speech.next++;
      renderRaw();
    }
    if (t > speech.length) speech = null; // finished talking; keeps recording silence
  }

  // Cleanup, as the LLM would: drop fillers, numerals for times, punctuation, keep CAPS words.
  function cleanUp(words) {
    const fillers = new Set(["um", "uh", "so", "like"]);
    let list = words.slice();
    while (list.length && fillers.has(list[0].text.toLowerCase())) list.shift();
    if (!list.length) return "";
    const out = [];
    list.forEach((w, i) => {
      let text = w.text === "ten" ? "10" : w.text;
      if (w.loud) text = text.toUpperCase();
      if (i === 0 && !w.loud) text = text[0].toUpperCase() + text.slice(1);
      out.push(text);
      if (w.text === "tomorrow" && i < list.length - 1) out[out.length - 1] += "?";
    });
    let sentence = out.join(" ");
    const lastWord = list[list.length - 1].text;
    if (!/[?.!]$/.test(sentence)) sentence += lastWord === "tomorrow" ? "?" : ".";
    return sentence;
  }

  function renderRaw() {
    if (!S.words.length) { rawOut.innerHTML = '<span class="muted">Listening…</span>'; return; }
    rawOut.textContent = S.words.map((w) => (w.loud ? w.text.toUpperCase() : w.text)).join(" ");
  }

  // ---------- Actions ----------
  function focusField(on) {
    S.focused = on;
    field.classList.toggle("focused", on);
    if (S.mode === "idle") A.size.to(on ? G.mic : G.dot, 480, 0.86);
    updateHint();
  }

  function startRecording() {
    clearTimers();
    S.mode = "recording";
    S.words = [];
    S.startedAt = performance.now();
    speech = buildSpeech(S.startedAt);
    renderRaw();
    A.size.to(G.confirm, 480, 0.86);
    A.flow.to(1, 260, 0.6);
    later(80, () => A.panel.to(1, 260, 1));
    later(200, () => A.knob.to(1, 520, 1));
    later(300, () => A.timer.to(1, 520, 1));
    updateHint();
  }

  function collapse() {
    A.timer.to(0, 700, 1);
    A.panel.to(0, 420, 1);
    A.knob.to(0, 700, 1);
    later(140, () => A.flow.to(0, 320, 0.85));
    speech = null;
  }

  function finish() {
    clearTimers();
    if (S.dragging) release(S.dockedRight ? W : 0);
    S.mode = "processing";
    collapse();
    A.size.to(G.mic, 480, 0.86);
    updateHint();
    later(1100, () => {
      const text = cleanUp(S.words);
      if (text) inject(text);
      S.mode = "message";
      S.message = text ? "Inserted" : "Nothing heard";
      A.size.to(0, 480, 0.86);
      A.pill.to(1, 480, 0.86);
      updateHint();
      later(1600, () => {
        A.pill.to(0, 480, 0.86);
        later(220, () => {
          S.mode = "idle";
          A.size.to(S.focused ? G.mic : G.dot, 480, 0.86);
          updateHint();
        });
      });
    });
  }

  function cancel() {
    clearTimers();
    if (S.dragging) release(S.dockedRight ? W : 0);
    S.mode = "idle";
    S.words = [];
    rawOut.innerHTML = '<span class="muted">Cancelled</span>';
    collapse();
    A.size.to(S.focused ? G.mic : G.dot, 480, 0.86);
    updateHint();
  }

  function inject(text) {
    S.injected = S.injected ? S.injected + " " + text : text;
    fieldText.textContent = S.injected;
    fieldText.classList.remove("placeholder");
    send.disabled = false;
    cleanOut.textContent = text;
    restartAnimation(cleanOut, "landed");
    restartAnimation(field, "landed");
    focusField(true);
  }

  function restartAnimation(el, cls) {
    el.classList.remove(cls);
    void el.offsetWidth;
    el.classList.add(cls);
  }

  function sendMessage() {
    if (!S.injected) return;
    const bubble = document.createElement("p");
    bubble.className = "bubble out new";
    bubble.textContent = S.injected;
    chat.appendChild(bubble);
    while (chat.children.length > 6) chat.removeChild(chat.firstElementChild);
    S.injected = "";
    fieldText.textContent = "Message";
    fieldText.classList.add("placeholder");
    send.disabled = true;
  }

  function setLoud(on) {
    S.loudNext = on;
    loudBtn.setAttribute("aria-pressed", String(on));
  }

  function reset() {
    clearTimers();
    speech = null;
    Object.assign(S, { mode: "idle", words: [], injected: "", dragging: false, loudNext: false, dockedRight: true });
    morphBtn.setAttribute("aria-pressed", "false");
    setLoud(false);
    for (const k of ["flow", "knob", "timer", "panel", "merge", "pill"]) A[k].snap(0);
    A.dir.snap(1);
    A.x.snap(W - G.inset); A.y.snap(H * 0.56);
    fieldText.textContent = "Message"; fieldText.classList.add("placeholder"); send.disabled = true;
    rawOut.innerHTML = '<span class="muted">Nothing yet</span>';
    cleanOut.innerHTML = '<span class="muted">Nothing yet</span>';
    focusField(false);
    A.size.snap(G.dot);
  }

  function updateHint() {
    const text = {
      idle: S.focused ? "Tap the mic to start talking." : "Tap the message box on the phone, then the mic.",
      recording: "Talking… tap ✓ to drop the text in, ✕ to cancel, or drag the bubble.",
      processing: "Transcribing and cleaning up…",
      message: S.message === "Inserted" ? "Dropped into the message box. Press send, or talk again." : "Nothing was heard. Try again.",
    }[S.mode];
    hint.textContent = text;
    hMain.setAttribute("aria-label", S.mode === "recording" ? "Finish and insert" : "Start dictation");
    hCancel.tabIndex = S.mode === "recording" ? 0 : -1;
    recordBtn.textContent = S.mode === "recording" ? "Cancel recording" : "Start recording";
    recordBtn.disabled = S.mode === "processing";
    confirmBtn.disabled = S.mode !== "recording";
  }

  // ---------- Pointer: tap vs. drag on the overlay ----------
  let press = null;
  function onDown(e, target) {
    e.preventDefault();
    try { target.setPointerCapture(e.pointerId); } catch (_) { /* synthetic events */ }
    press = { id: e.pointerId, target, x0: e.clientX, y0: e.clientY, lastX: e.clientX, lastY: e.clientY, moved: false,
      fingerX: A.x.v, fingerY: A.y.v };
  }
  function onMove(e) {
    if (!press || e.pointerId !== press.id) return;
    const dx = e.clientX - press.lastX, dy = e.clientY - press.lastY;
    press.lastX = e.clientX; press.lastY = e.clientY;
    if (!press.moved && Math.hypot(e.clientX - press.x0, e.clientY - press.y0) > 6) {
      press.moved = true;
      S.dragging = true;
      if (S.mode === "recording") A.merge.to(1, 520, 0.82);
    }
    if (!press.moved) return;
    press.fingerX += dx; press.fingerY += dy;
    A.x.to(rubber(press.fingerX, 0, W), 400, 0.5);
    A.y.to(rubber(press.fingerY, 60, H - 60), 400, 0.5);
  }
  function onUp(e) {
    if (!press || e.pointerId !== press.id) return;
    const { moved, target } = press;
    press = null;
    if (moved) {
      release(A.x.t + A.x.vel * 0.12);
    } else {
      activate(target);
    }
  }
  // Let go: split back into buttons + strip on a bouncy spring and dock to the nearer edge.
  function release(flungX) {
    S.dragging = false;
    morphBtn.setAttribute("aria-pressed", "false");
    A.merge.to(0, 220, 0.5);
    S.dockedRight = flungX > W / 2;
    A.dir.to(S.dockedRight ? 1 : -1, 300, 0.8);
    A.x.to(S.dockedRight ? W - G.inset : G.inset, 400, 0.5);
    A.y.to(Math.min(H - 110, Math.max(110, A.y.t + A.y.vel * 0.12)), 400, 0.5);
    snapping = true;
  }

  // The Drag / Morph toggle: lift the bubble to the middle (folded), then drop it on the other side.
  function toggleMorph() {
    if (!S.dragging) {
      if (S.mode !== "recording") { focusField(true); startRecording(); }
      S.dragging = true;
      morphBtn.setAttribute("aria-pressed", "true");
      A.merge.to(1, 520, 0.82);
      A.x.to(W / 2, 260, 0.62);
      A.y.to(A.y.t - 60, 260, 0.62);
      hint.textContent = "Folded into a line between two dots. Press Drag / Morph again to drop it on the other side.";
    } else {
      release(S.dockedRight ? 0 : W);
      updateHint();
    }
  }

  function rubber(v, min, max) {
    const limit = 40;
    const resist = (o) => limit * (1 - 1 / (o / limit + 1));
    if (v < min) return min - resist(min - v);
    if (v > max) return max + resist(v - max);
    return v;
  }
  function activate(target) {
    if (target === hMain) {
      if (S.mode === "idle" || S.mode === "message") startRecording();
      else if (S.mode === "recording") finish();
    } else if (target === hCancel && S.mode === "recording") {
      cancel();
    }
  }
  for (const h of [hMain, hCancel, hViz]) {
    h.addEventListener("pointerdown", (e) => onDown(e, h));
    h.addEventListener("pointermove", onMove);
    h.addEventListener("pointerup", onUp);
    h.addEventListener("pointercancel", onUp);
  }
  // Keyboard: buttons fire click without pointer events.
  hMain.addEventListener("click", (e) => { if (e.detail === 0) activate(hMain); });
  hCancel.addEventListener("click", (e) => { if (e.detail === 0) activate(hCancel); });

  field.addEventListener("click", () => focusField(true));
  screen.addEventListener("pointerdown", (e) => {
    if (e.target === screen || e.target.closest(".chat, .chat-head, .statusbar")) focusField(false);
  });
  send.addEventListener("click", sendMessage);
  loudBtn.addEventListener("click", () => setLoud(!S.loudNext));
  resetBtn.addEventListener("click", reset);
  recordBtn.addEventListener("click", () => {
    if (S.mode === "recording") cancel();
    else if (S.mode !== "processing") { focusField(true); startRecording(); }
  });
  confirmBtn.addEventListener("click", () => { if (S.mode === "recording") finish(); });
  morphBtn.addEventListener("click", toggleMorph);

  // ---------- Drawing ----------
  const dpr = Math.min(window.devicePixelRatio || 1, 3);
  canvas.width = W * dpr; canvas.height = H * dpr;
  let snapping = false;

  const clamp01 = (v) => Math.min(1, Math.max(0, v));
  const smooth = (a, b, x) => { const t = clamp01((x - a) / (b - a)); return t * t * (3 - 2 * t); };
  const lerp = (a, b, t) => a + (b - a) * t;
  const mixColor = (a, b, t) => {
    const pa = [parseInt(a.slice(1, 3), 16), parseInt(a.slice(3, 5), 16), parseInt(a.slice(5, 7), 16)];
    const pb = [parseInt(b.slice(1, 3), 16), parseInt(b.slice(3, 5), 16), parseInt(b.slice(5, 7), 16)];
    return `rgb(${pa.map((v, i) => Math.round(lerp(v, pb[i], t))).join(",")})`;
  };

  function placeHandle(el, cx, cy, w, h, show) {
    el.hidden = !show;
    if (!show) return;
    el.style.width = `${w}px`; el.style.height = `${h}px`;
    el.style.transform = `translate(${cx - w / 2}px, ${cy - h / 2}px)`;
  }

  // Dots on a square grid light up by their distance from the strip's rounded contour, so they
  // radiate from its top, bottom and both ends. Drawn before ✓ and ✕, which cover its edges.
  const hash = (n) => { const v = Math.sin(n * 127.1 + 311.7) * 43758.547; return v - Math.floor(v); };
  function drawVisualizer(cx, cy, alpha, scale, level, now) {
    const pitch = 4.4, r = 1.4;
    const fieldW = (G.vizW + 2 * (G.gap + G.cancel / 2)) * scale, fieldH = G.vizH * scale;
    const capR = G.stripH / 2, halfLen = G.vizW / 2 - capR;
    const maxUp = fieldH / 2 - capR - r, maxSide = fieldW / 2 - halfLen - capR - r;
    const halfCols = Math.floor((fieldW / 2 - r) / pitch), halfRows = Math.floor((fieldH / 2 - r) / pitch);
    const phase = now / 1000 * (1 + 7 * level);
    for (let i = -halfCols; i <= halfCols; i++) {
      const px = i * pitch, qx = Math.max(-halfLen, Math.min(halfLen, px)), dx = px - qx;
      for (let k = -halfRows; k <= halfRows; k++) {
        const py = k * pitch, dist = Math.hypot(dx, py), d = dist - capR;
        if (d < pitch * 0.35) continue;
        const nx = dx / dist, ny = py / dist;
        const maxR = 1 / Math.hypot(nx / maxSide, ny / maxUp);
        const around = (Math.atan2(py, px * (maxUp / (halfLen + maxSide))) / (2 * Math.PI) + 1) % 1;
        const lane = Math.floor(around * 40);
        const fromMiddle = (Math.abs(qx) + Math.abs(dx)) / (halfLen + maxSide);
        const osc = 0.5 + 0.5 * Math.sin(phase * (1.4 + 2.6 * hash(lane)) * 2.2 + 6.28 * hash(lane + 17));
        const travel = 0.5 + 0.5 * Math.sin(around * 6.28 * 3 - phase * 4);
        const shape = 0.3 + 0.7 * (0.55 * osc + 0.45 * travel);
        const speech = Math.min(1, level * 1.25 * (1 - 0.4 * fromMiddle));
        const idle = 0.06 + 0.04 * (0.5 + 0.5 * Math.sin(now / 625 + around * 12));
        const fraction = idle + (1 - idle) * Math.pow(speech, 0.8) * shape;
        const reach = pitch * 0.6 + fraction * (maxR - pitch * 0.6);
        const grow = clamp01((reach - d) / pitch + 1);
        if (grow <= 0.05) continue;
        const t = clamp01(d / maxR);
        ctx.globalAlpha = alpha * (1 - 0.25 * t);
        ctx.fillStyle = t < 0.35 ? "#A8C7FA" : COLORS.accent;
        ctx.beginPath(); ctx.arc(cx + px, cy + py, r * (1 - 0.2 * t) * grow, 0, Math.PI * 2); ctx.fill();
      }
    }
    ctx.globalAlpha = 1;
  }

  function drawBand(cx, cy, alpha) {
    const w = G.vizW + 2 * (G.gap + G.cancel / 2) - 16, h = 48;
    const off = drawBand.off || (drawBand.off = document.createElement("canvas"));
    off.width = w * dpr; off.height = h * dpr;
    const o = off.getContext("2d");
    o.setTransform(dpr, 0, 0, dpr, 0, 0);
    const v = o.createLinearGradient(0, 0, 0, h);
    v.addColorStop(0, "rgba(11,11,18,0)"); v.addColorStop(0.22, "rgba(11,11,18,0.3)");
    v.addColorStop(0.5, "rgba(11,11,18,1)"); v.addColorStop(0.78, "rgba(11,11,18,0.3)"); v.addColorStop(1, "rgba(11,11,18,0)");
    o.fillStyle = v; o.fillRect(0, 0, w, h);
    o.globalCompositeOperation = "destination-in";
    const hz = o.createLinearGradient(0, 0, w, 0);
    hz.addColorStop(0, "rgba(0,0,0,0)"); hz.addColorStop(0.25, "rgba(0,0,0,0.85)");
    hz.addColorStop(0.5, "rgba(0,0,0,1)"); hz.addColorStop(0.75, "rgba(0,0,0,0.85)"); hz.addColorStop(1, "rgba(0,0,0,0)");
    o.fillStyle = hz; o.fillRect(0, 0, w, h);
    ctx.globalAlpha = alpha * 0.85;
    ctx.drawImage(off, cx - w / 2, cy - h / 2, w, h);
    ctx.globalAlpha = 1;
  }

  function roundRect(x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y); ctx.arcTo(x + w, y, x + w, y + h, r); ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r); ctx.arcTo(x, y, x + w, y, r); ctx.closePath();
  }

  function drawIcon(kind, cx, cy, s, color, alpha) {
    if (alpha <= 0.01 || s <= 0.01) return;
    ctx.save();
    ctx.globalAlpha = alpha; ctx.strokeStyle = color; ctx.fillStyle = color;
    ctx.translate(cx, cy); ctx.scale(s, s);
    ctx.lineCap = "round"; ctx.lineJoin = "round";
    if (kind === "check") {
      ctx.lineWidth = 2.6; ctx.beginPath(); ctx.moveTo(-7, 0.5); ctx.lineTo(-2.2, 5.2); ctx.lineTo(7.5, -5); ctx.stroke();
    } else if (kind === "close") {
      ctx.lineWidth = 2.2; ctx.beginPath(); ctx.moveTo(-5, -5); ctx.lineTo(5, 5); ctx.moveTo(5, -5); ctx.lineTo(-5, 5); ctx.stroke();
    } else if (kind === "mic") {
      roundRect(-3.6, -9, 7.2, 12, 3.6); ctx.fill();
      ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(0, -1.5, 7, 0.15 * Math.PI, 0.85 * Math.PI); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(0, 5.6); ctx.lineTo(0, 9); ctx.stroke();
    } else if (kind === "spin") {
      const a = (performance.now() / 160) % (Math.PI * 2);
      ctx.lineWidth = 2.4; ctx.beginPath(); ctx.arc(0, 0, 8, a, a + Math.PI * 1.4); ctx.stroke();
    }
    ctx.restore();
  }

  let last = performance.now();
  function frame() {
    // One clock for everything (rAF timestamps can trail performance.now() set in event handlers).
    const now = performance.now();
    const dt = Math.max(0, Math.min(0.05, (now - last) / 1000));
    last = now;

    if (S.mode === "recording") {
      advanceSpeech(now);
      A.level.to(speechLevel(now), 900, 0.9);
    } else {
      A.level.to(0, 900, 0.9);
    }
    for (const s of Object.values(A)) s.step(dt);

    // Edge bounce on the release spring: reflect off the docked position instead of passing it.
    if (snapping) {
      const target = A.x.t, out = S.dockedRight ? 1 : -1;
      if ((A.x.v - target) * out > 0 && A.x.vel * out > 0) { A.x.v = 2 * target - A.x.v; A.x.vel *= -0.45; }
      if (Math.abs(A.x.v - target) < 0.3 && Math.abs(A.x.vel) < 4) snapping = false;
    }

    draw(now);
    requestAnimationFrame(frame);
  }

  function draw(now) {
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, W, H);
    const ax = A.x.v, ay = A.y.v;
    const dir = A.dir.v; // +1 docked right: inward is -x
    const m = A.merge.v, mc = clamp01(m);
    const side = smooth(0.15, 0.85, Math.abs(dir));
    const f = A.flow.v;
    const at = (u) => ax - dir * u; // inward coordinate → screen x

    // Field + backdrop band.
    const p = A.panel.v;
    if (p > 0.002) {
      const vx = at(G.vizCenter);
      drawBand(vx, ay, p * side * (1 - 0.85 * mc)); // fades while folded, so the line reads clean
      drawVisualizer(vx, ay, p * (1 - 0.35 * mc) * side, 0.8 + 0.2 * p, A.level.v, now);
    }

    // Strip (or the drag line), separate from both buttons.
    let cancelSize = 0;
    if (f > 0.01) {
      const cancelU = G.cancelCenter * f;
      const restHalf = (G.stripH / 2) * (0.55 + 0.45 * clamp01(f));
      const lineHalf = (G.line / 2) * (1 + 0.6 * A.level.v);
      const half = lerp(restHalf, lineHalf, mc);
      const dragInset = G.dragDot / 2 + 3.5;
      const start = lerp(G.stripStart, dragInset, mc);
      const end = lerp(cancelU - G.cancel / 2 - G.gap, cancelU - dragInset, mc);
      if (end > start + 1) {
        const x1 = at(start), x2 = at(end);
        ctx.globalAlpha = 0.9;
        ctx.fillStyle = mixColor(COLORS.stripSolid, COLORS.accent, mc);
        roundRect(Math.min(x1, x2), ay - half, Math.abs(x2 - x1), half * 2, half);
        ctx.fill();
        ctx.globalAlpha = 1;
      }

      // Timer centered on the strip.
      const tAlpha = A.timer.v * clamp01(1 - 3 * m) * side;
      if (tAlpha > 0.01) {
        const secs = S.mode === "recording" ? Math.max(0, Math.floor((now - S.startedAt) / 1000)) : lastSecs;
        lastSecs = secs;
        ctx.globalAlpha = tAlpha;
        ctx.fillStyle = COLORS.white;
        ctx.font = '600 10.5px Figtree, system-ui, sans-serif';
        ctx.textAlign = "center"; ctx.textBaseline = "middle";
        ctx.fillText(`${Math.floor(secs / 60)}:${String(secs % 60).padStart(2, "0")}`, at(G.vizCenter), ay + 0.5);
        ctx.globalAlpha = 1;
      }

      // Cancel ✕ button.
      const emerge = smooth(0.1, 0.55, f);
      cancelSize = lerp(G.cancel, G.dragDot, mc) * emerge;
      if (cancelSize > 0.5) {
        ctx.globalAlpha = 0.9;
        ctx.fillStyle = mixColor(COLORS.stripSolid, COLORS.accent, mc);
        ctx.beginPath(); ctx.arc(at(cancelU), ay, cancelSize / 2, 0, Math.PI * 2); ctx.fill();
        ctx.globalAlpha = 1;
        drawIcon("close", at(cancelU), ay, 0.6 + 0.4 * A.knob.v, COLORS.white, A.knob.v * clamp01(1 - 2.5 * m));
      }
      placeHandle(hCancel, at(cancelU), ay, Math.max(40, cancelSize), Math.max(40, cancelSize), S.mode === "recording" && emerge > 0.5);
      placeHandle(hViz, at(G.vizCenter), ay, G.vizW, G.vizH, S.mode === "recording" && p > 0.5);
    } else {
      placeHandle(hCancel, 0, 0, 0, 0, false);
      placeHandle(hViz, 0, 0, 0, 0, false);
    }

    // Primary circle: dot → mic → ✓ → spinner, on the anchor; a small dot in a drag.
    const size = lerp(A.size.v, G.dragDot, S.mode === "recording" || m > 0.01 ? mc : 0);
    if (size > 0.8) {
      const translucent = S.mode === "idle" && !S.focused;
      const breathe = S.mode === "recording" ? 1 + 0.08 * A.level.v * (1 - mc) : 1;
      ctx.save();
      ctx.shadowColor = "rgba(40,24,120,0.35)";
      ctx.shadowBlur = translucent ? 3 : 10; ctx.shadowOffsetY = translucent ? 1 : 3;
      ctx.globalAlpha = translucent ? 0.78 : 0.96;
      ctx.fillStyle = COLORS.accentDeep;
      ctx.beginPath(); ctx.arc(ax, ay, (size / 2) * breathe, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
      const iconScale = Math.min(1, size / G.mic) * (1 - clamp01(2.5 * m));
      const kind = S.mode === "recording" ? "check" : S.mode === "processing" ? "spin" : S.focused || S.mode === "message" ? "mic" : null;
      if (kind) drawIcon(kind, ax, ay, Math.max(0, iconScale) * (kind === "mic" ? 1 : 1.05), COLORS.white, iconScale > 0.2 ? 1 : iconScale * 5);
    }
    placeHandle(hMain, ax, ay, Math.max(44, size), Math.max(44, size), S.mode !== "message");

    // Message pill ("Inserted"), unfolding from the anchor.
    const pill = A.pill.v;
    if (pill > 0.01) {
      ctx.save();
      ctx.globalAlpha = clamp01(pill);
      ctx.font = '600 13px Figtree, system-ui, sans-serif';
      const label = S.message;
      const w = ctx.measureText(label).width + 52, h = 40;
      const s = 0.6 + 0.4 * pill;
      const edgeX = ax + dir * (G.mic / 2);
      ctx.translate(edgeX, ay); ctx.scale(s, s);
      const x = dir > 0 ? -w : 0;
      ctx.fillStyle = S.message === "Inserted" ? "#D6F5EC" : "#FFE1DE";
      ctx.shadowColor = "rgba(40,24,120,0.25)"; ctx.shadowBlur = 10; ctx.shadowOffsetY = 3;
      roundRect(x, -h / 2, w, h, 20); ctx.fill();
      ctx.shadowColor = "transparent";
      const ink = S.message === "Inserted" ? "#00513F" : "#7A1A12";
      drawIcon("check", x + 20, 0, 0.75, ink, 1);
      ctx.fillStyle = ink; ctx.textAlign = "left"; ctx.textBaseline = "middle";
      ctx.fillText(label, x + 34, 0.5);
      ctx.restore();
    }
  }
  let lastSecs = 0;

  // A small API for the chapter tour (tour.js) to drive the same demo.
  window.MurmurDemo = {
    reset, focusField, startRecording, finish, cancel, toggleMorph, setLoud,
    get mode() { return S.mode; },
    get dragging() { return S.dragging; },
  };

  reset();
  last = performance.now();
  requestAnimationFrame(frame);
})();
