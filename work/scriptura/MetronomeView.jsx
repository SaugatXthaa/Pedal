import { useState, useRef, useEffect, useCallback } from "react";
import { toast } from "@/components/ui/use-toast";

/* MetroPulse metronome — same-to-same port of the reference design in
   scriptura-web. Dark slate-blue theme (#59699A) with cyan accent, light
   theme (#F2F3F7 / purple) switchable from the hamburger sheet. Everything
   (bpm, sound, volume, eq, stickF, ts, theme) persists in "sc_mp1".
   Audio: drift-free lookahead scheduler (setInterval + scheduled queue)
   feeding mpHit() through a 3-band EQ chain (lowshelf 320 → peaking 1200 →
   highshelf 4200). Knob = drag to set BPM, quick tap = tap tempo. */

const TS_LIST = ["1/4", "2/4", "3/4", "4/4", "5/4", "6/4", "7/4", "5/8", "6/8", "7/8", "9/8", "12/8"];
const TS_BEATS = { "1/4": 1, "2/4": 2, "3/4": 3, "4/4": 4, "5/4": 5, "6/4": 6, "7/4": 7, "5/8": 5, "6/8": 6, "7/8": 7, "9/8": 9, "12/8": 12 };

const MP_SOUNDS = [
  { id: "click", label: "CLICK", f: 1900, type: "square", d: 0.03, g: 0.32 },
  { id: "ping", label: "PING", f: 1244, type: "sine", d: 0.16, g: 0.34 },
  { id: "stick", label: "STICK", f: 2300, type: "triangle", d: 0.018, g: 0.42 },
  { id: "block", label: "WOODEN BLOCK", f: 820, type: "sine", d: 0.06, g: 0.5 },
  { id: "drum", label: "DRUM", f: 170, type: "sine", d: 0.13, g: 0.6 },
];

const DEFAULTS = {
  bpm: 100, tsIdx: 3, sound: "stick", volume: 0.85,
  eqOn: true, eq: { pitch: 0, low: 0, mid: 0, high: 0 },
  stickF: 2300, theme: "dark", pal: "cold", accent: true,
};

/* knob angle: 30 BPM → -125°, 240 BPM → +125° (0° = up) */
const mpAngle = (bpm) => -125 + ((Math.min(240, Math.max(30, bpm)) - 30) / 210) * 250;
const mpBpmFromAngle = (a) => Math.round(30 + ((Math.min(125, Math.max(-125, a)) + 125) / 250) * 210);
const mpPol = (a, r) => {
  const rad = (a * Math.PI) / 180;
  return { x: 130 + r * Math.sin(rad), y: 130 - r * Math.cos(rad) };
};

function loadSaved() {
  const out = { ...DEFAULTS, eq: { ...DEFAULTS.eq } };
  try {
    const saved = JSON.parse(localStorage.getItem("sc_mp1") || "null");
    if (saved) {
      if (TS_LIST.includes(saved.ts)) out.tsIdx = TS_LIST.indexOf(saved.ts);
      if (MP_SOUNDS.some((s) => s.id === saved.sound)) out.sound = saved.sound;
      if (typeof saved.volume === "number") out.volume = Math.min(1, Math.max(0, saved.volume));
      if (typeof saved.eqOn === "boolean") out.eqOn = saved.eqOn;
      if (saved.eq && typeof saved.eq === "object") {
        ["pitch", "low", "mid", "high"].forEach((k) => {
          if (typeof saved.eq[k] === "number") out.eq[k] = saved.eq[k];
        });
      }
      if (typeof saved.stickF === "number") out.stickF = Math.min(3600, Math.max(1200, saved.stickF));
      if (saved.theme === "light" || saved.theme === "dark") out.theme = saved.theme;
      if (saved.pal === "cold" || saved.pal === "metal") out.pal = saved.pal;
      if (typeof saved.accent === "boolean") out.accent = saved.accent;
      if (typeof saved.bpm === "number") out.bpm = Math.min(240, Math.max(30, Math.round(saved.bpm)));
    }
  } catch (e) { /* ignore */ }
  return out;
}

const THEME_OPTIONS = [["cold", "COLD BLUES", "#7B6FEA"], ["metal", "METAL", "#8FE7F7"]];

/* MetroPulse palettes (dark default, light via toggle) */
const THEMES = {
  dark: {
    "--bg": "#59699A", "--sheet": "#4B5A88", "--ink": "#FFFFFF",
    "--dim": "rgba(255,255,255,.66)", "--faint": "rgba(255,255,255,.34)",
    "--acc": "#8FE7F7", "--knobHi": "#6878A6", "--knobLo": "#4C5B8D",
    "--playbg": "#FFFFFF", "--playfg": "#46558A", "--tick": "rgba(255,255,255,.4)",
  },
  light: {
    "--bg": "#F2F3F7", "--sheet": "#FFFFFF", "--ink": "#3B4262",
    "--dim": "rgba(59,66,98,.62)", "--faint": "rgba(59,66,98,.3)",
    "--acc": "#7B6FEA", "--knobHi": "#FFFFFF", "--knobLo": "#E2E4EF",
    "--playbg": "#3B4262", "--playfg": "#FFFFFF", "--tick": "rgba(59,66,98,.3)",
  },
};

/* METAL palette (reference set 2) — steel backgrounds layered over the base theme */
const METAL = {
  dark: {
    "--bg": "#54606F", "--sheet": "#47525F", "--acc": "#8FE7F7",
    "--knobHi": "#67737F", "--knobLo": "#4B5663", "--playfg": "#47525F",
  },
  light: {
    "--bg": "#ECEEF1", "--ink": "#454F5E", "--dim": "rgba(69,79,94,.62)",
    "--faint": "rgba(69,79,94,.3)", "--knobLo": "#DCE0E6", "--playbg": "#454F5E",
  },
};

const SHEET_T = "transform .3s cubic-bezier(.2,.8,.2,1)";
const EQ_DEFS = [
  { k: "pitch", label: "PITCH", min: -1.5, max: 1.5, step: 0.1, dec: 1 },
  { k: "low", label: "LOW", min: -20, max: 20, step: 1, dec: 0 },
  { k: "mid", label: "MID", min: -20, max: 20, step: 1, dec: 0 },
  { k: "high", label: "HIGH", min: -20, max: 20, step: 1, dec: 0 },
];

export default function MetronomeView({ onBack }) {
  const [saved] = useState(loadSaved);

  const [bpm, setBpm] = useState(saved.bpm);
  const [playing, setPlaying] = useState(false);
  const [beat, setBeat] = useState(-1);
  const [tsIdx, setTsIdx] = useState(saved.tsIdx);
  const [sound, setSound] = useState(saved.sound);
  const [volume, setVolume] = useState(saved.volume);
  const [eqOn, setEqOn] = useState(saved.eqOn);
  const [eq, setEq] = useState(saved.eq);
  const [stickF, setStickF] = useState(saved.stickF);
  const [theme, setTheme] = useState(saved.theme);
  const [pal, setPal] = useState(saved.pal || "cold");
  const [accent, setAccent] = useState(saved.accent !== false);
  const [preview, setPreview] = useState(null);
  const [sheet, setSheet] = useState(null); // null | "click" | "sig" | "vol"
  const [modOpen, setModOpen] = useState(false);

  /* live refs for the scheduler / audio graph */
  const ctxRef = useRef(null);
  const chainRef = useRef(null);
  const noiseBufRef = useRef(null);
  const timerRef = useRef(null);
  const beatRef = useRef(0);
  const nextTimeRef = useRef(0);
  const scheduledRef = useRef([]);
  const previewTimerRef = useRef(null);

  const bpmRef = useRef(bpm);
  const tsIdxRef = useRef(tsIdx);
  const soundRef = useRef(sound);
  const volumeRef = useRef(volume);
  const eqOnRef = useRef(eqOn);
  const eqRef = useRef(eq);
  const stickFRef = useRef(stickF);
  const themeRef = useRef(theme);
  const palRef = useRef(pal);
  const accentRef = useRef(accent);
  useEffect(() => { bpmRef.current = bpm; }, [bpm]);
  useEffect(() => { tsIdxRef.current = tsIdx; }, [tsIdx]);
  useEffect(() => { soundRef.current = sound; }, [sound]);
  useEffect(() => { volumeRef.current = volume; }, [volume]);
  useEffect(() => { eqOnRef.current = eqOn; }, [eqOn]);
  useEffect(() => { eqRef.current = eq; }, [eq]);
  useEffect(() => { stickFRef.current = stickF; }, [stickF]);
  useEffect(() => { themeRef.current = theme; }, [theme]);
  useEffect(() => { palRef.current = pal; }, [pal]);
  useEffect(() => { accentRef.current = accent; }, [accent]);

  const persist = useCallback((patch) => {
    try {
      localStorage.setItem("sc_mp1", JSON.stringify({
        ts: TS_LIST[tsIdxRef.current], sound: soundRef.current, volume: volumeRef.current,
        eqOn: eqOnRef.current, eq: eqRef.current, stickF: stickFRef.current,
        theme: themeRef.current, bpm: bpmRef.current,
        pal: palRef.current, accent: accentRef.current,
        ...(patch || {}),
      }));
    } catch (e) { /* ignore */ }
    // theme / palette changes drive the app-wide theme (AppContext bridge)
    if (patch && ("theme" in patch || "pal" in patch)) {
      window.dispatchEvent(new CustomEvent("sc-theme-changed"));
    }
  }, []);

  /* EQ chain: input → lowshelf 320 → peaking 1200 → highshelf 4200 → out */
  const applyEq = useCallback(() => {
    const ch = chainRef.current;
    if (!ch) return;
    ch.low.gain.value = eqOnRef.current ? eqRef.current.low : 0;
    ch.mid.gain.value = eqOnRef.current ? eqRef.current.mid : 0;
    ch.high.gain.value = eqOnRef.current ? eqRef.current.high : 0;
  }, []);
  useEffect(() => { applyEq(); }, [eq, eqOn, applyEq]);

  const ensureCtx = useCallback(() => {
    if (!ctxRef.current) ctxRef.current = new (window.AudioContext || window.webkitAudioContext)();
    if (ctxRef.current.state === "suspended") ctxRef.current.resume().catch(() => {});
    return ctxRef.current;
  }, []);

  const ensureChain = useCallback(() => {
    const ctx = ensureCtx();
    if (chainRef.current) return chainRef.current;
    const input = ctx.createGain();
    const low = ctx.createBiquadFilter(); low.type = "lowshelf"; low.frequency.value = 320;
    const mid = ctx.createBiquadFilter(); mid.type = "peaking"; mid.frequency.value = 1200; mid.Q.value = 1;
    const high = ctx.createBiquadFilter(); high.type = "highshelf"; high.frequency.value = 4200;
    const out = ctx.createGain();
    input.connect(low); low.connect(mid); mid.connect(high); high.connect(out); out.connect(ctx.destination);
    chainRef.current = { input, low, mid, high, out };
    applyEq();
    return chainRef.current;
  }, [ensureCtx, applyEq]);

  const pitchMul = () => Math.pow(2, (eqOnRef.current ? eqRef.current.pitch : 0) / 12);

  const noiseBuf = (ctx) => {
    if (!noiseBufRef.current) {
      const len = Math.floor(ctx.sampleRate * 0.06);
      noiseBufRef.current = ctx.createBuffer(1, len, ctx.sampleRate);
      const d = noiseBufRef.current.getChannelData(0);
      for (let i = 0; i < len; i++) d[i] = Math.random() * 2 - 1;
    }
    return noiseBufRef.current;
  };

  /* one MetroPulse hit at an exact AudioContext time */
  const mpHit = useCallback((id, when, accent) => {
    const ctx = ctxRef.current;
    if (!ctx) return;
    const s = MP_SOUNDS.find((x) => x.id === id) || MP_SOUNDS[0];
    const chain = ensureChain();
    const pm = pitchMul();
    const g = ctx.createGain();
    g.connect(chain.input);
    const vol = (volumeRef.current == null ? 0.85 : volumeRef.current) * (accent ? 1.5 : 1) * s.g;
    if (id === "stick") {
      /* band-passed noise burst — pitch set by the little stick slider */
      const src = ctx.createBufferSource(); src.buffer = noiseBuf(ctx);
      const bp = ctx.createBiquadFilter(); bp.type = "bandpass";
      bp.frequency.value = Math.min(6000, Math.max(400, (stickFRef.current || 2300) * pm * (accent ? 1.25 : 1)));
      bp.Q.value = 1.4;
      src.connect(bp); bp.connect(g);
      g.gain.setValueAtTime(0, when);
      g.gain.linearRampToValueAtTime(vol, when + 0.001);
      g.gain.exponentialRampToValueAtTime(0.0001, when + 0.05);
      src.start(when); src.stop(when + 0.08);
      return;
    }
    const o = ctx.createOscillator();
    o.type = s.type;
    const f = s.f * pm * (accent ? (id === "drum" ? 1.18 : 1.32) : 1);
    if (id === "ping") {
      o.frequency.setValueAtTime(f * 1.18, when);
      o.frequency.exponentialRampToValueAtTime(f, when + 0.09);
    } else if (id === "block") {
      o.frequency.setValueAtTime(f * 1.22, when);
      o.frequency.exponentialRampToValueAtTime(f * 0.72, when + 0.05);
    } else if (id === "drum") {
      o.frequency.setValueAtTime(f, when);
      o.frequency.exponentialRampToValueAtTime(f * 0.55, when + 0.11);
    } else {
      o.frequency.value = f;
    }
    o.connect(g);
    g.gain.setValueAtTime(0, when);
    g.gain.linearRampToValueAtTime(vol, when + 0.002);
    g.gain.exponentialRampToValueAtTime(0.0001, when + s.d + 0.03);
    o.start(when); o.stop(when + s.d + 0.08);
  }, [ensureChain]);

  const mpPreview = useCallback((id) => {
    try {
      const ctx = ensureCtx();
      mpHit(id, ctx.currentTime + 0.01, false);
      setPreview(id);
      if (previewTimerRef.current) clearTimeout(previewTimerRef.current);
      previewTimerRef.current = setTimeout(() => setPreview((p) => (p === id ? null : p)), 420);
    } catch (e) { /* ignore */ }
  }, [ensureCtx, mpHit]);

  /* drift-free lookahead scheduler (setInterval + scheduled queue) */
  const scheduler = useCallback(() => {
    const ctx = ctxRef.current;
    if (!ctx) return;
    const LOOKAHEAD_S = 0.1;
    while (nextTimeRef.current < ctx.currentTime + LOOKAHEAD_S) {
      const beats = TS_BEATS[TS_LIST[tsIdxRef.current]];
      const b = beatRef.current;
      const beatIdx = b % beats;
      try { mpHit(soundRef.current, nextTimeRef.current, beatIdx === 0 && accentRef.current !== false); } catch (e) { /* ignore */ }
      scheduledRef.current.push({ time: nextTimeRef.current, beat: beatIdx });
      beatRef.current = b + 1;
      nextTimeRef.current += 60 / bpmRef.current;
    }
    while (scheduledRef.current.length && scheduledRef.current[0].time <= ctx.currentTime) {
      const { beat: b } = scheduledRef.current.shift();
      setBeat(b);
    }
  }, [mpHit]);

  const start = useCallback(() => {
    ensureCtx();
    const ctx = ctxRef.current;
    beatRef.current = 0;
    scheduledRef.current = [];
    nextTimeRef.current = ctx.currentTime + 0.12;
    setPlaying(true);
    scheduler();
    timerRef.current = setInterval(scheduler, 25);
  }, [scheduler, ensureCtx]);

  const stop = useCallback(() => {
    if (timerRef.current) { clearInterval(timerRef.current); timerRef.current = null; }
    scheduledRef.current = [];
    setPlaying(false);
    setBeat(-1);
  }, []);

  const togglePlay = useCallback(() => {
    if (playing) stop();
    else start();
  }, [playing, start, stop]);

  useEffect(() => () => {
    if (timerRef.current) clearInterval(timerRef.current);
    if (previewTimerRef.current) clearTimeout(previewTimerRef.current);
    if (ctxRef.current) { ctxRef.current.close().catch(() => {}); ctxRef.current = null; }
  }, []);

  /* tap tempo: average the gaps inside a 2s window */
  const tapsRef = useRef([]);
  const tapTempo = useCallback(() => {
    const now = performance.now();
    const taps = tapsRef.current.filter((t) => now - t < 2000);
    taps.push(now);
    tapsRef.current = taps;
    if (taps.length >= 2) {
      const gaps = [];
      for (let i = 1; i < taps.length; i++) gaps.push(taps[i] - taps[i - 1]);
      const avg = gaps.reduce((a, b) => a + b, 0) / gaps.length;
      const next = Math.min(240, Math.max(30, Math.round(60000 / avg)));
      setBpm(next);
      persist({ bpm: next });
    }
  }, [persist]);

  const nudge = (d) => setBpm((v) => {
    const nv = Math.min(240, Math.max(30, v + d));
    persist({ bpm: nv });
    return nv;
  });

  /* ── knob drag/tap (bindKnob port) ── */
  const knobDrag = useRef({ dragging: false, moved: false, sx: 0, sy: 0, t0: 0 });
  const knobSetFromEvent = (e) => {
    const rc = e.currentTarget.getBoundingClientRect();
    const cx = rc.left + rc.width / 2, cy = rc.top + rc.height / 2;
    const dx = e.clientX - cx, dy = e.clientY - cy;
    let a = (Math.atan2(dx, -dy) * 180) / Math.PI;
    a = Math.max(-125, Math.min(125, a));
    const nb = mpBpmFromAngle(a);
    if (nb !== bpmRef.current) { setBpm(nb); persist({ bpm: nb }); }
  };
  const onKnobDown = (e) => {
    const d = knobDrag.current;
    d.dragging = true; d.moved = false; d.sx = e.clientX; d.sy = e.clientY; d.t0 = performance.now();
    try { e.currentTarget.setPointerCapture(e.pointerId); } catch (err) { /* ignore */ }
  };
  const onKnobMove = (e) => {
    const d = knobDrag.current;
    if (!d.dragging) return;
    if (!d.moved && Math.hypot(e.clientX - d.sx, e.clientY - d.sy) > 7) d.moved = true;
    if (d.moved) knobSetFromEvent(e);
  };
  const onKnobUp = () => {
    const d = knobDrag.current;
    if (d.dragging && !d.moved && performance.now() - d.t0 < 300) tapTempo();
    d.dragging = false;
  };

  /* ── derived render values ── */
  const t = { ...(THEMES[theme] || THEMES.dark), ...(pal === "metal" ? (METAL[theme] || {}) : {}) };
  const beats = TS_BEATS[TS_LIST[tsIdx]];
  const shownBeat = playing && beat >= 0 ? ((beat % beats) + beats) % beats : -1;
  const knobAngle = mpAngle(bpm);
  // beat/BPM indicator — a curved arc segment riding ON the tick ring
  // (reference style), not a straight chord; a soft glow pulses on each beat
  const indW = 5.2;
  const indA0 = mpPol(knobAngle - indW, 118);
  const indA1 = mpPol(knobAngle + indW, 118);
  const indArc = `M ${indA0.x.toFixed(1)} ${indA0.y.toFixed(1)} A 118 118 0 0 1 ${indA1.x.toFixed(1)} ${indA1.y.toFixed(1)}`;
  const indGlow0 = mpPol(knobAngle - indW - 1.4, 118);
  const indGlow1 = mpPol(knobAngle + indW + 1.4, 118);
  const indGlow = `M ${indGlow0.x.toFixed(1)} ${indGlow0.y.toFixed(1)} A 118 118 0 0 1 ${indGlow1.x.toFixed(1)} ${indGlow1.y.toFixed(1)}`;
  const knobTicks = [];
  for (let k = 0; k <= 72; k++) {
    const a = -125 + (250 * k) / 72;
    /* reference style: slightly longer ticks at the MIN/MAX ends of the ring */
    const end = k <= 2 || k >= 70;
    const p0 = mpPol(a, end ? 108 : 112), p1 = mpPol(a, end ? 126 : 124);
    knobTicks.push({ a, ...p0, x1: p1.x, y1: p1.y });
  }
  /* MIN / MAX ride tangentially just outside the ring ends (reference style) */
  const pminL = mpPol(-125, 136), pmaxL = mpPol(125, 136);
  const knobShadow = theme === "light"
    ? "drop-shadow(0 14px 20px rgba(59,66,98,.22)) drop-shadow(0 2px 6px rgba(59,66,98,.12))"
    : "drop-shadow(0 16px 22px rgba(0,0,0,.25)) drop-shadow(0 3px 8px rgba(0,0,0,.16))";

  const sigOpen = sheet === "sig";
  const volOpen = sheet === "vol";
  const clickOpen = sheet === "click";

  /* ── shared inline style bits ── */
  const sheetStyle = {
    position: "absolute", left: 0, right: 0, bottom: 0, zIndex: 6, background: "var(--sheet)",
    borderRadius: "26px 26px 0 0", transform: "translateY(104%)", transition: SHEET_T,
    display: "flex", flexDirection: "column",
    padding: "8px 24px calc(16px + env(safe-area-inset-bottom))",
    boxShadow: "0 -14px 44px rgba(0,0,0,.3)", maxHeight: "78%",
  };
  const openSheetStyle = { ...sheetStyle, transform: "translateY(0)" };
  const confirmStyle = {
    flex: "0 0 auto", marginTop: 8, height: 50, borderRadius: 9999, border: "1.5px solid var(--faint)",
    color: "var(--ink)", fontSize: 12, fontWeight: 600, letterSpacing: 3, background: "none", cursor: "pointer",
  };
  const chkSvg = (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" style={{ width: 16, height: 16, flex: "0 0 auto" }}>
      <path d="M20 6 9 17l-5-5" />
    </svg>
  );

  const selectSound = (id) => { setSound(id); persist({ sound: id }); mpPreview(id); };

  /* stick pitch mini-slider (drag ref lives here so re-renders keep the drag) */
  const stickDragRef = useRef(false);
  const renderStickSlider = () => {
    const fromEv = (el, e) => {
      const rc = el.getBoundingClientRect();
      const tt = Math.min(1, Math.max(0, (e.clientX - rc.left) / rc.width));
      const nv = Math.round(1200 + tt * 2400);
      setStickF(nv);
      persist({ stickF: nv });
    };
    return (
      <span
        className="mstick"
        style={{ width: 58, height: 22, flex: "0 0 auto", position: "relative", display: "flex", alignItems: "center", touchAction: "none" }}
        onPointerDown={(e) => { stickDragRef.current = true; try { e.currentTarget.setPointerCapture(e.pointerId); } catch (err) { /* ignore */ } fromEv(e.currentTarget, e); }}
        onPointerMove={(e) => { if (stickDragRef.current) fromEv(e.currentTarget, e); }}
        onPointerUp={() => { stickDragRef.current = false; }}
        onPointerCancel={() => { stickDragRef.current = false; }}
      >
        <span style={{ position: "absolute", left: 0, right: 0, top: "50%", height: 1.5, background: "var(--faint)" }} />
        <span style={{
          position: "absolute", top: "50%", width: 12, height: 12, borderRadius: 9999, background: "var(--dim)",
          transform: "translate(-50%,-50%)", left: `${Math.min(100, Math.max(0, ((stickF - 1200) / 2400) * 100))}%`,
        }} />
      </span>
    );
  };

  /* ── EQ column (vertical drag slider, accent fill from center) ── */
  const eqDragRef = useRef({});
  const renderEqCol = (d) => {
    const fv = (v) => { const n = Number(v); return (n > 0 ? "+" : "") + n.toFixed(d.dec); };
    const p = (eq[d.k] - d.min) / (d.max - d.min);
    const c = (0 - d.min) / (d.max - d.min);
    const lo = Math.min(p, c), hi = Math.max(p, c);
    const fromEv = (el, e) => {
      const rc = el.getBoundingClientRect();
      const tt = 1 - (e.clientY - rc.top) / rc.height;
      let v = d.min + tt * (d.max - d.min);
      v = Math.min(d.max, Math.max(d.min, Math.round(v / d.step) * d.step));
      setEq((prev) => {
        if (prev[d.k] === v) return prev;
        persist({ eq: { ...prev, [d.k]: v } });
        return { ...prev, [d.k]: v };
      });
    };
    return (
      <div key={d.k} style={{ display: "flex", flexDirection: "column", alignItems: "center", gap: 8, width: 58, minHeight: 0 }}>
        <div style={{ fontSize: 8.5, letterSpacing: 1, color: "var(--faint)", height: 14, whiteSpace: "nowrap" }}>
          {fv(d.min)} · {fv(d.max)}
        </div>
        <div
          style={{ position: "relative", flex: "1 1 auto", minHeight: 90, width: 22, cursor: "pointer", touchAction: "none" }}
          onPointerDown={(e) => {
            eqDragRef.current[d.k] = true;
            try { e.currentTarget.setPointerCapture(e.pointerId); } catch (err) { /* ignore */ }
            fromEv(e.currentTarget, e);
          }}
          onPointerMove={(e) => { if (eqDragRef.current[d.k]) fromEv(e.currentTarget, e); }}
          onPointerUp={() => { eqDragRef.current[d.k] = false; }}
          onPointerCancel={() => { eqDragRef.current[d.k] = false; }}
        >
          <div style={{ position: "absolute", left: "50%", top: 0, bottom: 0, width: 1.5, background: "var(--faint)", transform: "translateX(-50%)" }} />
          <div style={{ position: "absolute", left: "50%", width: 1.5, background: "var(--acc)", transform: "translateX(-50%)", bottom: `${lo * 100}%`, top: `${(1 - hi) * 100}%` }} />
          <div style={{
            position: "absolute", left: "50%", top: `${(1 - p) * 100}%`, transform: "translate(-50%,-50%)", width: 24, height: 38,
            borderRadius: 12, cursor: "grab", touchAction: "none",
            background: "linear-gradient(180deg,var(--knobHi),var(--knobLo))",
            boxShadow: "0 4px 10px rgba(0,0,0,.3), inset 0 1px 0 rgba(255,255,255,.25)",
          }} />
        </div>
        <div style={{ fontSize: 9, letterSpacing: 2, color: "var(--dim)", height: 16 }}>{d.label}</div>
      </div>
    );
  };

  return (
    <div
      className="relative flex flex-col items-center overflow-hidden"
      style={{ ...t, height: "100%", minHeight: 560, background: "var(--bg)", color: "var(--ink)", userSelect: "none", WebkitUserSelect: "none" }}
    >
      {/* ── top bar (back chevron like the chord library) ── */}
      <div style={{ flex: "0 0 auto", display: "flex", alignItems: "center", justifyContent: "space-between", width: "100%", padding: "12px 14px 2px" }}>
        <div style={{ display: "flex", alignItems: "center", gap: 2 }}>
          <button aria-label="Modify sound" onClick={() => setModOpen(true)}
            style={{ width: 36, height: 36, display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", borderRadius: 10, background: "none", border: "none", cursor: "pointer" }}>
            {/* reference top-left icon: two vertical faders — opens MODIFY SOUND
                (pressing it used to navigate away, which read as "opens the
                Bible tab"; the reference design has no back arrow here) */}
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round">
              <path d="M9 4.5v15M15.5 4.5v15" />
              <circle cx="9" cy="9.5" r="2.2" />
              <circle cx="15.5" cy="14.5" r="2.2" />
            </svg>
          </button>
        </div>
        <span style={{ display: "flex", alignItems: "center", gap: 7, fontSize: 10.5, fontWeight: 600, letterSpacing: 3.5, color: "var(--dim)" }}>
          {/* reference logo wave: flat — peak — valley — flat pulse */}
          <svg width="17" height="12" viewBox="0 0 20 12" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
            <path d="M1.5 7h3l1.9-4.2 2.7 8.4 1.9-4.2H18" />
          </svg>
          METROPULSE
        </span>
        <button aria-label="Options" onClick={() => setSheet("sig")}
          style={{ width: 36, height: 36, display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", borderRadius: 10, background: "none", border: "none", cursor: "pointer" }}>
          {/* reference top-right settings icon: 3-line hamburger */}
          <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round">
            <path d="M4 7h16M4 12h16M4 17h16" />
          </svg>
        </button>
      </div>

      {/* ── time signature ── */}
      <div
        onClick={() => setSheet("sig")}
        style={{ flex: "0 0 auto", fontSize: 17, fontWeight: 500, letterSpacing: 1.5, marginTop: 3, cursor: "pointer", fontVariantNumeric: "tabular-nums" }}
      >
        {TS_LIST[tsIdx]}
      </div>

      {/* ── beat dots ── */}
      <div style={{ flex: "0 0 auto", display: "flex", gap: 34, alignItems: "center", marginTop: 12, height: 12 }}>
        {Array.from({ length: beats }).map((_, i) => (
          <i key={i} style={{
            width: 7, height: 7, borderRadius: 9999, background: "var(--faint)", display: "block",
            transition: "transform .1s, background .1s",
            ...(shownBeat === i ? { background: "var(--acc)", transform: "scale(1.5)", boxShadow: "0 0 9px var(--acc)" } : {}),
          }} />
        ))}
      </div>

      {/* ── notch divider + gear — full-width line with a wide, shallow, smooth
          dip (reference style); the gear cog sits centred inside the dip ── */}
      <div style={{ flex: "0 0 auto", position: "relative", width: "100%", height: 46, marginTop: 2 }}>
        <svg width="100%" height="46" viewBox="0 0 390 46" preserveAspectRatio="none" style={{ display: "block", position: "absolute", inset: 0 }}>
          <path d="M0 0.5 H130 C165 0.5 160 34 195 34 C230 34 225 0.5 260 0.5 H390" fill="none" stroke="var(--faint)" strokeWidth="1" vectorEffect="non-scaling-stroke" />
        </svg>
        <button aria-label="Modify sound" onClick={() => setModOpen(true)}
          style={{ position: "absolute", left: "50%", top: 1, transform: "translateX(-50%)", width: 44, height: 44, borderRadius: 9999, background: "transparent", display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", border: "none", cursor: "pointer" }}>
          {/* proper cog like the reference gear */}
          <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
            <path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.24a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.44.8a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.44.8a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.24a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.24a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.44-.8a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.44-.8a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.24a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z" />
            <circle cx="12" cy="12" r="3" />
          </svg>
        </button>
      </div>

      {/* ── BPM readout ── */}
      <div style={{ flex: "0 0 auto", display: "flex", flexDirection: "column", alignItems: "center", marginTop: 2 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 30 }}>
          <button aria-label="Slower" onClick={() => nudge(-1)}
            style={{ fontSize: 30, fontWeight: 300, color: "var(--dim)", width: 44, height: 46, display: "flex", alignItems: "center", justifyContent: "center", borderRadius: 12, background: "none", border: "none", cursor: "pointer" }}>−</button>
          <div style={{ fontSize: "clamp(56px,17vw,74px)", fontWeight: 200, lineHeight: 1.05, letterSpacing: 2, minWidth: 146, textAlign: "center", fontVariantNumeric: "tabular-nums" }}>
            {bpm}
          </div>
          <button aria-label="Faster" onClick={() => nudge(1)}
            style={{ fontSize: 30, fontWeight: 300, color: "var(--dim)", width: 44, height: 46, display: "flex", alignItems: "center", justifyContent: "center", borderRadius: 12, background: "none", border: "none", cursor: "pointer" }}>+</button>
        </div>
        <div style={{ fontSize: 10, letterSpacing: 5, color: "var(--dim)", marginTop: 0 }}>BPM</div>
      </div>

      {/* ── knob ── */}
      <div style={{ flex: "1 1 auto", minHeight: 0, width: "100%", display: "flex", alignItems: "center", justifyContent: "center", padding: "2px 0 0" }}>
        <svg
          viewBox="0 0 260 260" preserveAspectRatio="xMidYMid meet"
          onPointerDown={onKnobDown} onPointerMove={onKnobMove} onPointerUp={onKnobUp}
          onPointerCancel={() => { knobDrag.current.dragging = false; }}
          style={{ height: "100%", maxHeight: "100%", width: "auto", maxWidth: "min(80vw,344px)", cursor: "grab", touchAction: "none", filter: knobShadow }}
        >
          {knobTicks.map((k, i) => (
            <line key={i} x1={k.x.toFixed(1)} y1={k.y.toFixed(1)} x2={k.x1.toFixed(1)} y2={k.y1.toFixed(1)}
              style={{ stroke: k.a <= knobAngle ? "var(--acc)" : "var(--tick)" }} strokeWidth="1" strokeLinecap="round"
              opacity={k.a <= knobAngle ? 0.5 : 0.55} />
          ))}
          <path d={indGlow} style={{ stroke: "var(--acc)" }} strokeWidth="11" strokeLinecap="round"
            fill="none" opacity={shownBeat >= 0 ? 0.3 : 0} />
          <path id="mpind" d={indArc} style={{ stroke: "var(--acc)" }} strokeWidth="5" strokeLinecap="round"
            fill="none" />
          <circle cx="130" cy="130" r="97" style={{ fill: "var(--knobLo)" }} />
          <circle cx="130" cy="128" r="93" style={{ fill: "var(--knobHi)" }} />
          <ellipse cx="130" cy="92" rx="62" ry="26" fill="#FFFFFF" opacity=".045" />
          {/* fine coin-edge texture ring just inside the knob edge (reference) */}
          <circle cx="130" cy="130" r="88" fill="none" stroke="var(--dim)" strokeOpacity=".16" strokeWidth="7" strokeDasharray="1.6 3.6" />
          <circle cx="130" cy="130" r="93" fill="none" stroke="#000000" strokeOpacity=".08" strokeWidth="1.5" />
          <text x="130" y="135" textAnchor="middle" fontSize="12" fontWeight="600" letterSpacing="4" style={{ fill: "var(--dim)" }}>TAP</text>
          <text x={pminL.x.toFixed(1)} y={(pminL.y + 3).toFixed(1)} transform={`rotate(-35 ${pminL.x.toFixed(1)} ${(pminL.y + 3).toFixed(1)})`}
            fontSize="9" fontWeight="600" letterSpacing="1.5" style={{ fill: "var(--dim)" }} textAnchor="middle">MIN</text>
          <text x={pmaxL.x.toFixed(1)} y={(pmaxL.y + 3).toFixed(1)} transform={`rotate(35 ${pmaxL.x.toFixed(1)} ${(pmaxL.y + 3).toFixed(1)})`}
            fontSize="9" fontWeight="600" letterSpacing="1.5" style={{ fill: "var(--dim)" }} textAnchor="middle">MAX</text>
        </svg>
      </div>

      {/* ── bottom row ── */}
      <div style={{ flex: "0 0 auto", display: "flex", alignItems: "center", justifyContent: "space-between", width: "100%", padding: "6px 30px calc(14px + env(safe-area-inset-bottom))" }}>
        <button aria-label="Volume" onClick={() => setSheet("vol")}
          style={{ width: 42, height: 42, display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", background: "none", border: "none", cursor: "pointer" }}>
          <svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
            <path d="M11 5 6 9H3v6h3l5 4z" /><path d="M15.5 8.5a5 5 0 0 1 0 7" /><path d="M18.6 5.4a9.5 9.5 0 0 1 0 13.2" />
          </svg>
        </button>
        <button aria-label={playing ? "Pause" : "Play"} onClick={togglePlay}
          style={{
            width: 62, height: 62, borderRadius: 9999, background: "transparent", display: "flex", alignItems: "center",
            justifyContent: "center", transition: "transform .08s", border: "none", cursor: "pointer",
          }}>
          {/* reference: bare triangle / pause bars, no circle */}
          {playing ? (
            <svg width="30" height="30" viewBox="0 0 24 24" style={{ fill: "var(--ink)" }}><path d="M7 5h4v14H7zM13 5h4v14h-4z" /></svg>
          ) : (
            <svg width="30" height="30" viewBox="0 0 24 24" style={{ fill: "var(--ink)" }}><path d="M8 5v14l11-7z" /></svg>
          )}
        </button>
        <button aria-label="Click sound" onClick={() => setSheet("click")}
          style={{ width: 42, height: 42, display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", background: "none", border: "none", cursor: "pointer" }}>
          {/* reference: single eighth note */}
          <svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
            <circle cx="10.5" cy="17" r="2.9" />
            <path d="M13.4 17V5.6c2.3.4 4 1.5 4.8 3.4" />
          </svg>
        </button>
      </div>

      {/* ── click-sound sheet ── */}
      <div style={clickOpen ? openSheetStyle : sheetStyle}>
        <div style={{ fontSize: 11.5, fontWeight: 600, letterSpacing: 3.5, color: "var(--dim)", textAlign: "center", padding: "12px 0 6px", flex: "0 0 auto" }}>
          CLICK SOUND
        </div>
        <div style={{ flex: "1 1 auto", minHeight: 0, overflowY: "auto", scrollbarWidth: "none" }}>
          {MP_SOUNDS.map((s) => {
            const sel = sound === s.id;
            return (
              <div
                key={s.id}
                onClick={(e) => {
                  if (e.target.closest(".pp") || e.target.closest(".mstick")) return;
                  selectSound(s.id);
                }}
                style={{ display: "flex", alignItems: "center", gap: 10, padding: "12px 2px", cursor: "pointer" }}
              >
                <span style={{
                  flex: 1, fontSize: 12.5, fontWeight: 600, letterSpacing: 2.5,
                  color: sel ? "var(--acc)" : "var(--dim)", display: "flex", alignItems: "center", gap: 12, whiteSpace: "nowrap",
                }}>
                  <span style={{ opacity: sel ? 1 : 0, color: "var(--acc)", display: "flex" }}>{chkSvg}</span>
                  {s.label}
                </span>
                {s.id === "stick" && renderStickSlider()}
                <button
                  className="pp"
                  aria-label={`Preview ${s.label}`}
                  onClick={(e) => { e.stopPropagation(); mpPreview(s.id); }}
                  style={{
                    width: 38, height: 38, flex: "0 0 auto", borderRadius: 9999, border: "1.5px solid",
                    borderColor: preview === s.id ? "var(--acc)" : "var(--faint)",
                    display: "flex", alignItems: "center", justifyContent: "center",
                    color: preview === s.id ? "var(--acc)" : "var(--dim)", background: "none", cursor: "pointer",
                  }}
                >
                  {preview === s.id ? (
                    <svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="M7 5h4v14H7zM13 5h4v14h-4z" /></svg>
                  ) : (
                    <svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor" style={{ marginLeft: 2 }}><path d="M8 5v14l11-7z" /></svg>
                  )}
                </button>
              </div>
            );
          })}
        </div>
        <button style={confirmStyle} onClick={() => setSheet(null)}>CONFIRM</button>
      </div>

      {/* ── time-signature + theme sheet ── */}
      <div style={sigOpen ? openSheetStyle : sheetStyle}>
        <div style={{ fontSize: 11.5, fontWeight: 600, letterSpacing: 3.5, color: "var(--dim)", textAlign: "center", padding: "12px 0 6px", flex: "0 0 auto" }}>
          TIME SIGNATURE
        </div>
        <div style={{ flex: "1 1 auto", minHeight: 0, overflowY: "auto", scrollbarWidth: "none" }}>
          {TS_LIST.map((ts, i) => {
            const sel = i === tsIdx;
            return (
              <div key={ts} onClick={() => { setTsIdx(i); beatRef.current = 0; persist({ ts: ts }); }}
                style={{ display: "flex", alignItems: "center", gap: 10, padding: "10px 2px", cursor: "pointer" }}>
                <span style={{
                  flex: 1, fontSize: 12.5, fontWeight: 600, letterSpacing: 2.5,
                  color: sel ? "var(--acc)" : "var(--dim)", display: "flex", alignItems: "center", gap: 12, whiteSpace: "nowrap",
                }}>
                  <span style={{ opacity: sel ? 1 : 0, color: "var(--acc)", display: "flex" }}>{chkSvg}</span>
                  {ts}
                </span>
              </div>
            );
          })}
          <div style={{ fontSize: 11.5, fontWeight: 600, letterSpacing: 3.5, color: "var(--dim)", textAlign: "center", padding: "2px 0 6px", flex: "0 0 auto" }}>
            THEME
          </div>
          <div style={{ display: "flex", gap: 10, padding: "2px 0 8px" }}>
            {THEME_OPTIONS.map(([id, label, dot]) => (
              <button key={id} onClick={() => { setPal(id); persist({ pal: id }); }}
                style={{
                  ...confirmStyle, height: 44, flex: 1, fontSize: 10.5, letterSpacing: 1.6, marginTop: 0, gap: 8,
                  display: "flex", alignItems: "center", justifyContent: "center",
                  borderColor: pal === id ? "var(--acc)" : "var(--faint)", color: pal === id ? "var(--acc)" : "var(--ink)",
                }}>
                <span style={{ width: 12, height: 12, borderRadius: 99, background: dot, flex: "0 0 auto" }} />
                {label}
              </button>
            ))}
          </div>
          <div style={{ display: "flex", gap: 10, padding: "0 0 8px" }}>
            {["dark", "light"].map((th) => (
              <button key={th} onClick={() => { setTheme(th); persist({ theme: th }); }}
                style={{ ...confirmStyle, height: 40, flex: 1, fontSize: 11, marginTop: 0 }}>
                {th.toUpperCase()}
              </button>
            ))}
          </div>
          <div style={{ display: "flex", alignItems: "center", padding: "4px 2px 10px" }}>
            <span style={{ flex: 1, fontSize: 12.5, fontWeight: 600, letterSpacing: 2.5, color: "var(--dim)", whiteSpace: "nowrap" }}>
              ACCENT FIRST BEAT
            </span>
            <button onClick={() => { const nv = !accent; setAccent(nv); persist({ accent: nv }); }}
              aria-label="Accent first beat"
              style={{ width: 52, height: 26, borderRadius: 99, border: "none", padding: 0, position: "relative", cursor: "pointer", background: accent ? "var(--acc)" : "var(--faint)", transition: "background .2s" }}>
              <i style={{ position: "absolute", top: 3, left: accent ? 29 : 3, width: 20, height: 20, borderRadius: 99, background: "#fff", transition: "left .2s", boxShadow: "0 1px 4px rgba(0,0,0,.25)" }} />
            </button>
          </div>
        </div>
        <button style={{ ...confirmStyle, marginTop: 2 }} onClick={() => setSheet(null)}>CONFIRM</button>
      </div>

      {/* ── volume sheet ── */}
      <div style={volOpen ? { ...openSheetStyle, alignItems: "center", gap: 14 } : sheetStyle}>
        <div style={{ fontSize: 11.5, fontWeight: 600, letterSpacing: 3.5, color: "var(--dim)", textAlign: "center", padding: "12px 0 6px", flex: "0 0 auto", width: "100%" }}>
          VOLUME
        </div>
        <input type="range" min="0" max="1" step="0.01" value={volume} aria-label="Volume"
          onChange={(e) => { const v = parseFloat(e.target.value); setVolume(v); persist({ volume: v }); }}
          style={{ width: "100%", accentColor: "var(--acc)" }} />
        <button style={confirmStyle} onClick={() => setSheet(null)}>CONFIRM</button>
      </div>

      {/* ── modify-sound overlay (slide in from right) ── */}
      <div style={{
        position: "absolute", inset: 0, zIndex: 7, background: "var(--bg)", display: "flex",
        flexDirection: "column", alignItems: "center", transform: modOpen ? "translateX(0)" : "translateX(103%)", transition: SHEET_T,
      }}>
        <div style={{ flex: "0 0 auto", display: "flex", alignItems: "center", justifyContent: "space-between", width: "100%", padding: "12px 14px 0" }}>
          <button aria-label="Back" onClick={() => setModOpen(false)}
            style={{ width: 36, height: 36, display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", borderRadius: 10, background: "none", border: "none", cursor: "pointer" }}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
              <path d="M19 12H5" /><path d="m12 19-7-7 7-7" />
            </svg>
          </button>
          <b style={{ fontSize: 12, fontWeight: 600, letterSpacing: 3.5, color: "var(--dim)" }}>MODIFY SOUND</b>
          <button aria-label="Options" onClick={() => setSheet("sig")}
            style={{ width: 36, height: 36, display: "flex", alignItems: "center", justifyContent: "center", color: "var(--dim)", borderRadius: 10, background: "none", border: "none", cursor: "pointer" }}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round">
              <path d="M4 7h16M4 12h16M4 17h16" />
            </svg>
          </button>
        </div>

        <div style={{ flex: "0 0 auto", display: "flex", alignItems: "center", gap: 14, justifyContent: "center", padding: "14px 0 6px", fontSize: 9, letterSpacing: 2.5, color: "var(--dim)" }}>
          <span>OFF</span>
          <button
            aria-label="EQ on/off"
            onClick={() => setEqOn((v) => { const nv = !v; persist({ eqOn: nv }); return nv; })}
            style={{
              width: 52, height: 26, borderRadius: 9999, background: eqOn ? "var(--acc)" : "var(--faint)",
              position: "relative", transition: "background .2s", border: "none", padding: 0, cursor: "pointer",
            }}
          >
            <i style={{
              position: "absolute", top: 3, left: eqOn ? 29 : 3, width: 20, height: 20, borderRadius: 9999,
              background: "#fff", transition: "left .2s", boxShadow: "0 1px 4px rgba(0,0,0,.25)", display: "block",
            }} />
          </button>
          <span>ON</span>
        </div>

        <div style={{ flex: "1 1 auto", minHeight: 0, width: "100%", display: "flex", justifyContent: "space-evenly", alignItems: "stretch", padding: "4px 14px" }}>
          {EQ_DEFS.map((d) => renderEqCol(d))}
        </div>

        <div style={{ flex: "0 0 auto", display: "flex", gap: 12, width: "100%", padding: "8px 18px calc(18px + env(safe-area-inset-bottom))" }}>
          <button
            onClick={() => { persist(); toast({ id: "sound-saved", title: "Sound saved" }); }}
            style={{
              flex: 1, height: 50, borderRadius: 14, border: "1.5px solid var(--faint)", color: "var(--ink)",
              fontSize: 11.5, fontWeight: 600, letterSpacing: 2.5, background: "none",
              display: "flex", alignItems: "center", justifyContent: "center", gap: 8, cursor: "pointer",
            }}
          >
            SAVE
          </button>
          <button
            onClick={() => mpPreview(sound)}
            style={{
              flex: 1, height: 50, borderRadius: 14, border: "1.5px solid var(--faint)", color: "var(--ink)",
              fontSize: 11.5, fontWeight: 600, letterSpacing: 2.5, background: "none",
              display: "flex", alignItems: "center", justifyContent: "center", gap: 8, cursor: "pointer",
            }}
          >
            <svg width="12" height="12" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z" /></svg>
            PREVIEW
          </button>
        </div>
      </div>
    </div>
  );
}
