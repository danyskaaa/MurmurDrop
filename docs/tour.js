/* MurmurDrop page: the chapter tour that drives the live phone (app.js), feature cards, the
   usage-stats card and the page theme. Touching the phone or the controls pauses the tour. */
(() => {
  "use strict";
  const D = window.MurmurDemo;
  const reduceMotion = matchMedia("(prefers-reduced-motion: reduce)");
  const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

  // ───────── Chapters: each is a short script of demo actions ─────────
  const CHAPTERS = [
    {
      n: 1, tab: "Docked & ready", dur: 6, icon: "dot",
      title: "A dot until you can type.",
      text: "Outside text fields the bubble shrinks to a quiet dot on the screen edge. Tap into a field and it becomes the mic.",
      steps: [[0, () => D.reset()], [1.6, () => D.focusField(true)]],
    },
    {
      n: 2, tab: "Recording", dur: 8, icon: "wave",
      title: "Talk, and watch the strip.",
      text: "Tap the mic: ✕ slides out, the timer strip runs between ✓ and ✕, and dots radiate around the strip with your voice. Say a word louder and it comes back in CAPS.",
      steps: [[0, () => { D.reset(); D.focusField(true); }], [0.6, () => D.startRecording()], [3.0, () => D.setLoud(true)]],
    },
    {
      n: 3, tab: "Drag & morph", dur: 6.5, icon: "drag",
      title: "Fold it out of the way.",
      text: "Drag the bubble and ✓ and ✕ shrink into two dots on either side of a thin line. Let go and it springs to the nearest edge.",
      steps: [[0, () => { D.reset(); D.focusField(true); D.startRecording(); }], [1.4, () => D.toggleMorph()], [4.0, () => D.toggleMorph()]],
    },
    {
      n: 4, tab: "Drop the text", dur: 7.5, icon: "drop",
      title: "Clean text lands in the field.",
      text: "Press ✓: Groq Whisper transcribes, Groq or Gemini drops the ums and fixes punctuation, and the sentence goes straight into the message box.",
      steps: [[0, () => { D.reset(); D.focusField(true); D.startRecording(); }], [3.4, () => D.finish()]],
    },
  ];

  const ICONS = {
    dot: "M12 12m-3 0a3 3 0 1 0 6 0a3 3 0 1 0-6 0M12 3v2M12 19v2M3 12h2M19 12h2",
    wave: "M4 12h1M8 8v8M12 5v14M16 9v6M20 11v2",
    drag: "M5 12h14M3 12m-1.5 0a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0M21 12m-1.5 0a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0M12 5l-2 2M12 5l2 2M12 19l-2-2M12 19l2-2",
    drop: "M12 3s-6 6.5-6 10.5a6 6 0 0 0 12 0C18 9.5 12 3 12 3zM9.5 14l1.8 1.8L15 12",
  };

  const tabsEl = document.getElementById("tabs");
  const captionEl = document.getElementById("caption");
  const playBtn = document.getElementById("play");
  const playIcon = document.getElementById("playIcon");

  tabsEl.innerHTML = CHAPTERS.map((c) => `
    <button class="tab" role="tab" type="button" aria-selected="false" data-ch="${c.n}">
      <b>${c.n}. ${esc(c.tab)} <small>${c.dur}s</small></b>
      <span class="bar"><i></i></span>
    </button>`).join("");
  const tabs = [...tabsEl.querySelectorAll(".tab")];

  let ch = 1, t = 0, stepIndex = 0, playing = false, lastNow = 0, rafId = 0;
  let started = false;

  function onChapter() {
    const c = CHAPTERS[ch - 1];
    tabs.forEach((el, i) => el.setAttribute("aria-selected", String(i === ch - 1)));
    captionEl.innerHTML = `<div class="fade"><h2>${esc(c.title)}</h2><p>${esc(c.text)}</p></div>`;
  }
  function goTo(n, autoplay = true) {
    started = true; // an explicit choice wins over the autoplay start
    ch = n; t = 0; stepIndex = 0;
    onChapter();
    runSteps();
    paintBars();
    if (autoplay && !reduceMotion.matches) setPlaying(true);
  }
  function runSteps() {
    const steps = CHAPTERS[ch - 1].steps;
    while (stepIndex < steps.length && steps[stepIndex][0] <= t) steps[stepIndex++][1]();
  }
  function paintBars() {
    tabs.forEach((el, i) => {
      const p = i < ch - 1 ? 1 : i === ch - 1 ? Math.min(1, t / CHAPTERS[i].dur) : 0;
      el.querySelector(".bar i").style.transform = `scaleX(${p})`;
    });
  }
  function frame(now) {
    rafId = 0;
    if (!playing) return;
    if (lastNow) t += (now - lastNow) / 1000;
    lastNow = now;
    runSteps();
    if (t >= CHAPTERS[ch - 1].dur) { goTo(ch % CHAPTERS.length + 1); return kick(); }
    paintBars();
    kick();
  }
  function kick() { if (!rafId && playing) { rafId = requestAnimationFrame(frame); } }
  function setPlaying(on) {
    playing = on;
    lastNow = 0;
    playBtn.setAttribute("aria-pressed", String(on));
    playBtn.setAttribute("aria-label", on ? "Pause the demo" : "Play the demo");
    playBtn.title = on ? "Pause" : "Play";
    playIcon.setAttribute("d", on ? "M7 5h3.5v14H7zM13.5 5H17v14h-3.5z" : "M8 5.5v13a1 1 0 0 0 1.5.86l10.2-6.5a1 1 0 0 0 0-1.72L9.5 4.64A1 1 0 0 0 8 5.5z");
    kick();
  }

  playBtn.addEventListener("click", () => {
    if (playing) return setPlaying(false);
    if (t >= CHAPTERS[ch - 1].dur || t === 0) goTo(ch); else setPlaying(true);
  });
  tabsEl.addEventListener("click", (e) => {
    const b = e.target.closest("[data-ch]");
    if (b) goTo(+b.dataset.ch);
  });
  tabsEl.addEventListener("keydown", (e) => {
    if (e.key !== "ArrowRight" && e.key !== "ArrowLeft") return;
    const next = (ch - 1 + (e.key === "ArrowRight" ? 1 : CHAPTERS.length - 1)) % CHAPTERS.length;
    goTo(next + 1);
    tabs[next].focus();
  });

  // Hands on the phone or the controls: the tour steps aside.
  const pauseForUser = () => { if (playing) setPlaying(false); };
  document.getElementById("screen").addEventListener("pointerdown", pauseForUser, true);
  document.querySelector(".console").addEventListener("pointerdown", pauseForUser, true);
  document.querySelector(".console").addEventListener("keydown", pauseForUser, true);

  document.getElementById("ctaTour").addEventListener("click", (e) => {
    e.preventDefault();
    goTo(1);
    document.getElementById("tour").scrollIntoView({ behavior: reduceMotion.matches ? "auto" : "smooth", block: "center" });
  });

  // Start: chapter 1 in place; play automatically once the phone is on screen.
  onChapter();
  paintBars();
  new IntersectionObserver((es) => {
    if (es[0].isIntersecting && !started) { started = true; if (!reduceMotion.matches) goTo(1); }
  }, { threshold: 0.35 }).observe(document.getElementById("tour"));

  // ───────── Feature cards (Material 3 shape icons, open their chapter) ─────────
  const cookie = (cx, cy, R, n, a, steps = 180) => {
    let d = "";
    for (let i = 0; i < steps; i++) {
      const th = (i / steps) * Math.PI * 2, r = R * (1 + a * Math.cos(n * th));
      d += (i ? "L" : "M") + (cx + Math.cos(th) * r).toFixed(1) + " " + (cy + Math.sin(th) * r).toFixed(1);
    }
    return d + "Z";
  };
  const SHAPES = [[9, 0.09], [6, 0.12], [12, 0.06], [4, 0.16]];
  const TONES = [
    ["var(--md-sys-color-primary-container)", "var(--md-sys-color-on-primary-container)"],
    ["var(--md-sys-color-secondary-container)", "var(--md-sys-color-on-secondary-container)"],
    ["var(--md-sys-color-tertiary-container)", "var(--md-sys-color-on-tertiary-container)"],
    ["var(--md-sys-color-surface-container-highest)", "var(--md-sys-color-on-surface)"],
  ];
  const COPY = [
    ["Works in any app", "In a text field the bubble is a mic button; everywhere else it's a dot you can ignore."],
    ["Shows it's listening", "A timer strip between ✓ and ✕, with crisp dots radiating around it. Room noise keeps them still."],
    ["Moves out of the way", "Drag it anywhere: it folds into a line between two dots and springs to the nearest edge."],
    ["Drops clean text in place", "Groq Whisper plus a Groq or Gemini cleanup, inserted by an accessibility service. Clipboard if a field refuses."],
  ];
  const grid = document.getElementById("featureGrid");
  grid.innerHTML = CHAPTERS.map((c, i) => {
    const [n, a] = SHAPES[i], [bg, fg] = TONES[i];
    return `<a class="feature" href="#tour" data-ch="${c.n}">
      <span class="shape-icon" aria-hidden="true"><svg class="bg" viewBox="0 0 64 64"><path d="${cookie(32, 32, 27, n, a)}" fill="${bg}"/></svg>
      <svg class="fg" viewBox="0 0 24 24" fill="none" stroke="${fg}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="${ICONS[c.icon]}"/></svg></span>
      <h3>${esc(COPY[i][0])}</h3><p>${esc(COPY[i][1])}</p>
      <span class="go">See it in the demo <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M5 12h14M13 6l6 6-6 6"/></svg></span>
    </a>`;
  }).join("");
  grid.addEventListener("click", (e) => {
    const b = e.target.closest("[data-ch]");
    if (!b) return;
    e.preventDefault();
    goTo(+b.dataset.ch);
    document.getElementById("tour").scrollIntoView({ behavior: reduceMotion.matches ? "auto" : "smooth", block: "center" });
  });

  // ───────── Usage stats card (sample data, same math as the app) ─────────
  const duration = (s) => {
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
    if (h) return m ? `${h}h ${m}m` : `${h}h`;
    if (m) return sec ? `${m}m ${sec}s` : `${m}m`;
    return `${sec}s`;
  };
  const WEEK = [[820, 410], [0, 0], [1340, 600], [960, 470], [1210, 560], [640, 300], [1080, 520]]; // [words, seconds], oldest → today
  const ALL = { words: 12480, seconds: 6720 };
  const STREAK = { current: 5, best: 14 }; // the last five days are active (the empty day breaks the run)
  const bars = document.getElementById("bars");
  const maxWords = Math.max(...WEEK.map((d) => d[0]));
  const dayName = (back) => new Date(Date.now() - back * 864e5).toLocaleDateString(undefined, { weekday: "short" }).slice(0, 2);
  bars.innerHTML = WEEK.map(([w, s], i) => {
    const back = 6 - i, cls = back === 0 ? "today" : w === 0 ? "empty" : "";
    const h = w === 0 ? 6 : 10 + 90 * (w / maxWords);
    return `<div class="${cls}" aria-label="${dayName(back)}: ${w} words, ${duration(s)}"><i style="height:${h}%"></i><span>${dayName(back)}</span></div>`;
  }).join("");
  function showPeriod(period) {
    const week = period === "week";
    const words = week ? WEEK.reduce((a, d) => a + d[0], 0) : ALL.words;
    const secs = week ? WEEK.reduce((a, d) => a + d[1], 0) : ALL.seconds;
    document.getElementById("mWords").textContent = words.toLocaleString("en-US");
    document.getElementById("mTime").textContent = duration(secs);
    document.getElementById("mStreak").textContent = `${STREAK.current} days`;
    document.getElementById("mStreakLabel").textContent = `streak · best ${STREAK.best}`;
    bars.hidden = !week;
    document.querySelectorAll(".segmented button").forEach((b) => b.setAttribute("aria-checked", String(b.dataset.period === period)));
  }
  document.querySelector(".segmented").addEventListener("click", (e) => {
    const b = e.target.closest("[data-period]");
    if (b) showPeriod(b.dataset.period);
  });
  showPeriod("all");

  // ───────── Page theme: a circular wave from the button (View Transitions) ─────────
  const themeBtn = document.getElementById("pageTheme");
  function syncThemeIcon() {
    const dark = document.documentElement.dataset.theme === "dark";
    document.getElementById("pageThemeIcon").setAttribute("d", dark
      ? "M12 8a4 4 0 100 8 4 4 0 000-8zM12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M4.93 19.07l1.41-1.41M17.66 6.34l1.41-1.41"
      : "M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z");
    themeBtn.setAttribute("aria-label", dark ? "Switch page to light theme" : "Switch page to dark theme");
  }
  syncThemeIcon();
  themeBtn.addEventListener("click", () => {
    const next = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
    const go = () => {
      document.documentElement.dataset.theme = next;
      try { localStorage.setItem("murmurdrop-promo-theme", next); } catch (e) { /* private mode */ }
      syncThemeIcon();
    };
    if (!document.startViewTransition || reduceMotion.matches) return go();
    const r = themeBtn.getBoundingClientRect();
    const x = r.left + r.width / 2, y = r.top + r.height / 2;
    const R = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y));
    document.startViewTransition(go).ready.then(() => {
      document.documentElement.animate(
        { clipPath: [`circle(0px at ${x}px ${y}px)`, `circle(${R}px at ${x}px ${y}px)`] },
        { duration: 480, easing: "cubic-bezier(0.2, 0, 0, 1)", pseudoElement: "::view-transition-new(root)" },
      );
    }).catch(() => {});
  });
})();
