import { useState, useRef, useEffect, useCallback, useMemo } from "react";
import { autoCorrelate } from "@/lib/pitchDetect";
import { noteToFrequency } from "@/lib/chordData";
import { playReferenceTone } from "@/lib/chordAudio";
import { TUNER_INSTR, TUNING_FAMILIES, splitNote, prettyNote } from "./tunerData";
import GIBSON_IMAGES from "./gibsonTunerImages";
import HEADSTOCK_IMAGES from "./headstockImages";
import { headstockSVG } from "./headstockSvg";

/* Gibson free online tuner — same-to-same port of gibson.app/guitar-tuner &
   gibson.app/bass-tuner with the reference round-2 tweaks:
   full-screen black page, gold "Start Tuning" button, ±50-cent needle gauge
   (left = flat → tune up, right = sharp → tune down, needle centres and turns
   green when in tune), Gibson headstock artwork with per-string highlight
   overlays for guitar/bass and photo/drawn artwork for the other instruments,
   round string pegs placed exactly at the artwork's tuner positions (peg size
   follows the artwork height so they never overlap), AUTO/MANUAL chips at the
   bottom (auto detects the string you play, manual shows pitch data for the
   selected string only) and the instrument selector in the top-right corner.
   The mic/pitch engine (getUserMedia → analyser → autoCorrelate, smoothing +
   streak lock) is unchanged. Fits one screen — no scrolling. */

// peg columns / vertical positions per artwork: string pegs sit exactly in line
// with the artwork's tuner buttons (fractions of artwork height, top→bottom per
// side), measured from the Gibson artwork and each instrument photo/drawing
const LAYOUTS = {
  guitar6: { cols: { left: [2, 1, 0], right: [3, 4, 5] }, tops: [12.2, 27.4, 42.5] },
  bass4: { cols: { left: [1, 0], right: [2, 3] }, tops: [13.4, 39.0] },
  uke: { cols: { left: [1, 0], right: [2, 3] }, tops: [23, 46] },
  bass5: { cols: { left: [2, 1, 0], right: [3, 4] }, tops: { left: [23, 35, 47], right: [34, 51] } },
  guitar7: { cols: { left: [6, 5, 4], right: [3, 2, 1, 0] }, tops: { left: [36, 47.5, 58.5], right: [32, 43.5, 55, 66] } },
  guitar12: { cols: { left: [4, 5, 2, 3, 0, 1], right: [6, 7, 8, 9, 10, 11] }, tops: [42, 50, 58, 66, 74, 82] },
  violin: { cols: { left: [0, 1], right: [2, 3] }, tops: { left: [29.1, 50.9], right: [40, 61.8] } },
  cello: { cols: { left: [0, 1], right: [2, 3] }, tops: { left: [29.1, 50.9], right: [40, 61.8] } },
  mandolin: { cols: { left: [0, 1], right: [2, 3] }, tops: [27.9, 45.5] },
  banjo: { cols: { left: [3, 2, 1, 0], right: [4] }, tops: { left: [30.3, 44.2, 58.2, 72.1], right: [26.7] } },
};
// photo artwork key per instrument head (fallback = drawn SVG)
const ART_KEY = { acoustic: "guitar6", ukulele: "uke", jbass: "bass4", electric7: "guitar7", black12: "guitar12", modern5: "bass5" };

// gauge polar helper — arc centre sits far BELOW the panel so the white arc
// sweeps shallow and wide (cx 180, cy 405.6, R 340, sweep ±28.5° = ±50 cents)
const gPol = (a, r) => {
  const rad = (a * Math.PI) / 180;
  return { x: 180 + r * Math.sin(rad), y: 405.6 - r * Math.cos(rad) };
};
const gArc = (a0, a1, r) => {
  const p0 = gPol(a0, r), p1 = gPol(a1, r);
  return `M ${p0.x.toFixed(1)} ${p0.y.toFixed(1)} A ${r} ${r} 0 0 1 ${p1.x.toFixed(1)} ${p1.y.toFixed(1)}`;
};

export default function TunerView({ instrument = "guitar", compact = false }) {
  const [instKey, setInstKey] = useState(instrument === "bass" ? "bass4" : "guitar6");

  const [listening, setListening] = useState(false);
  const [targetNote, setTargetNote] = useState(null); // { note, octave } of current target
  const [cents, setCents] = useState(null);           // smoothed deviation from target
  const [detectedFreq, setDetectedFreq] = useState(null);
  const [inTune, setInTune] = useState(false);
  const [manualIdx, setManualIdx] = useState(null);   // locked string (peg tap / LOCK)
  const [error, setError] = useState(null);
  const [sheetOpen, setSheetOpen] = useState(false);
  const [headsOpen, setHeadsOpen] = useState(false); // guitar heads as their own full page
  const [pegSz, setPegSz] = useState(50);
  const [artH, setArtH] = useState(null); // measured artwork height (width-capped)

  const audioCtxRef = useRef(null);
  const analyserRef = useRef(null);
  const streamRef = useRef(null);
  const rafRef = useRef(null);
  const bufRef = useRef(null);
  const smoothCentsRef = useRef(null);
  const prevTargetRef = useRef(null);
  const streakRef = useRef(0);
  const manualIdxRef = useRef(manualIdx);
  useEffect(() => { manualIdxRef.current = manualIdx; }, [manualIdx]);
  const imgsRef = useRef(null);
  /* anti-glitch guards: one start() at a time; detection ~30 Hz; UI state ~15 Hz;
     the rAF loop always calls the LATEST update via updateRef so an instrument
     switch mid-listening can never keep detecting against a stale target list */
  const startingRef = useRef(false);
  const updateRef = useRef(null);
  const lastDetectRef = useRef(0);
  const lastUiRef = useRef(0);
  const hadFreqRef = useRef(false);

  const head = useMemo(
    () => TUNING_FAMILIES.flatMap((f) => f.heads).find((h) => h.inst === instKey),
    [instKey]
  );
  const [tuningId, setTuningId] = useState(null);
  const tuning = useMemo(() => {
    const t = head?.tunings.find((x) => x.id === tuningId);
    return t || head?.tunings[0];
  }, [head, tuningId]);

  const targets = useMemo(() => (tuning?.notes || []).map((n) => splitNote(n)), [tuning]);

  const targetFreqs = useMemo(
    () => targets.map((n) => noteToFrequency(n.note, n.octave, 440)),
    [targets]
  );

  const findNearestTarget = useCallback((freq) => {
    let closest = 0, minDiff = Infinity;
    targetFreqs.forEach((tf, i) => {
      const diff = Math.abs(1200 * Math.log2(freq / tf));
      if (diff < minDiff) { minDiff = diff; closest = i; }
    });
    return closest;
  }, [targetFreqs]);

  const update = useCallback(() => {
    if (!analyserRef.current || !bufRef.current || !audioCtxRef.current) return;
    const now = performance.now();
    /* heavy O(n²) autocorrelation runs at ~30 Hz, not every display frame */
    if (now - lastDetectRef.current >= 33) {
      lastDetectRef.current = now;
      analyserRef.current.getFloatTimeDomainData(bufRef.current);

      let rms = 0;
      for (let i = 0; i < bufRef.current.length; i++) rms += bufRef.current[i] * bufRef.current[i];
      rms = Math.sqrt(rms / bufRef.current.length);

      const freq = autoCorrelate(bufRef.current, audioCtxRef.current.sampleRate);
      if (freq > 0 && freq < 2000) {
        hadFreqRef.current = true;
        // resolve target: the locked string wins, else nearest (auto)
        const idx = manualIdxRef.current != null && targets[manualIdxRef.current] ? manualIdxRef.current : findNearestTarget(freq);
        const tf = targetFreqs[idx];
        if (tf) {
          const rawCents = Math.round(1200 * Math.log2(freq / tf));
          const t = targets[idx];
          // jump straight to the new string when the target changes
          if (prevTargetRef.current !== idx) {
            smoothCentsRef.current = rawCents;
            prevTargetRef.current = idx;
          } else if (smoothCentsRef.current === null) {
            smoothCentsRef.current = rawCents;
          } else {
            smoothCentsRef.current = smoothCentsRef.current * 0.7 + rawCents * 0.3;
          }

          // sustained ±5 cents lock = in tune
          const locked = Math.abs(rawCents) <= 5 && rms > 0.02;
          streakRef.current = locked ? streakRef.current + 1 : 0;

          /* UI state updates at ~15 Hz and only when a value really changed —
             this is what kills the per-frame re-render flicker/pumping */
          if (now - lastUiRef.current >= 66) {
            lastUiRef.current = now;
            const c = Math.round(smoothCentsRef.current);
            setCents((prev) => (prev === c ? prev : c));
            setDetectedFreq((prev) => (prev === freq ? prev : freq));
            const it = streakRef.current > 8;
            setInTune((prev) => (prev === it ? prev : it));
            setTargetNote((prev) => (prev && prev.note === t.note && prev.octave === t.octave ? prev : { note: t.note, octave: t.octave }));
          }
        }
      } else {
        streakRef.current = 0;
        if (now - lastUiRef.current >= 66) {
          lastUiRef.current = now;
          setInTune(false);
          if (hadFreqRef.current) { hadFreqRef.current = false; setDetectedFreq(null); }
        }
      }
    }
    rafRef.current = requestAnimationFrame(() => { if (updateRef.current) updateRef.current(); });
  }, [findNearestTarget, targetFreqs, targets]);
  useEffect(() => { updateRef.current = update; }, [update]);

  const start = useCallback(async () => {
    if (streamRef.current || startingRef.current) return; // already listening / starting
    startingRef.current = true;
    setError(null);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false } });
      streamRef.current = stream;
      const ctx = new (window.AudioContext || window.webkitAudioContext)();
      audioCtxRef.current = ctx;
      const source = ctx.createMediaStreamSource(stream);
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 2048;
      source.connect(analyser);
      analyserRef.current = analyser;
      bufRef.current = new Float32Array(analyser.fftSize);
      smoothCentsRef.current = null;
      prevTargetRef.current = null;
      streakRef.current = 0;
      hadFreqRef.current = false;
      lastDetectRef.current = 0;
      setListening(true);
      rafRef.current = requestAnimationFrame(() => { if (updateRef.current) updateRef.current(); });
    } catch (err) {
      setError(err && (err.name === "NotAllowedError" || err.name === "SecurityError")
        ? "Microphone blocked — allow it in browser settings, then tap here"
        : "Tap to enable the microphone");
    } finally {
      startingRef.current = false;
    }
  }, []);

  const stop = useCallback(() => {
    if (rafRef.current) cancelAnimationFrame(rafRef.current);
    if (streamRef.current) streamRef.current.getTracks().forEach((t) => t.stop());
    if (audioCtxRef.current) audioCtxRef.current.close();
    streamRef.current = null;
    audioCtxRef.current = null;
    analyserRef.current = null;
    rafRef.current = null;
    setListening(false);
    setTargetNote(null);
    setDetectedFreq(null);
    setCents(null);
    setInTune(false);
  }, []);

  useEffect(() => () => stop(), [stop]);

  // detection starts automatically when the tuner is shown or the instrument
  // changes. iOS Safari/Chrome only grant the mic inside a user gesture: if the
  // automatic start was blocked, the floating "tap to enable" banner retries —
  // and unlike the old global pointerdown kicker it NEVER re-fires on every
  // random tap (that was what made the layout pump up and down on press).
  useEffect(() => { start(); }, [instKey, tuningId, start]);
  // release the mic (and the rAF loop) whenever the tab goes to the background
  useEffect(() => {
    const onVis = () => { if (document.hidden) stop(); };
    document.addEventListener("visibilitychange", onVis);
    return () => document.removeEventListener("visibilitychange", onVis);
  }, [stop]);

  const playTarget = (idx) => {
    const t = targets[idx];
    if (t) playReferenceTone(noteToFrequency(t.note, t.octave, 440));
  };

  // tap a peg: lock onto that string (tap again → unlock), hear its reference pitch
  const tapPeg = (idx) => {
    if (manualIdx === idx) { setManualIdx(null); return; }
    setManualIdx(idx);
    prevTargetRef.current = null;
    playTarget(idx);
  };

  const switchTuning = (hd, tn) => {
    stop();
    setSheetOpen(false);
    setInstKey(hd.inst);
    setTuningId(tn.id);
    setManualIdx(null);
    setTargetNote(null);
    setCents(null);
    setInTune(false);
    setError(null);
  };

  /* ── display wiring ── */
  const needleDeg = cents === null ? 0 : (Math.max(-50, Math.min(50, cents)) / 50) * 28.5;
  const off = listening && cents !== null && !inTune;
  const domeFill = inTune ? "url(#gpgDomeG)" : "url(#gpgDomeR)";
  const glowCol = inTune ? "#7CEFC8" : "#FF5A3C";
  const statusText = !listening
    ? ""
    : cents === null
      ? (manualIdx != null && targets[manualIdx] ? `Play string ${prettyNote(targets[manualIdx].note)}` : "Listening…")
      : inTune ? "PERFECT" : cents < 0 ? "PULL UP" : "TUNE DOWN";
  const statusFill = inTune ? "#7CEFC8" : off ? "#FF8A66" : "#A8ADB5";

  // which string is being tuned: detected target, else the locked peg; null = plain artwork
  const detIdx = targetNote
    ? targets.findIndex((t) => t.note === targetNote.note && t.octave === targetNote.octave)
    : -1;
  const showIdx = detIdx >= 0 ? detIdx : (manualIdx ?? null);
  const stringLabel = showIdx != null && targets[showIdx] ? "STRING: " + prettyNote(targets[showIdx].note) : "";
  // deviation from the target shown in Hz, like the reference (-31.2 Hz / 0.1 Hz)
  const devIdx = detIdx >= 0 ? detIdx : manualIdx;
  const freqText = listening
    ? (detectedFreq != null
      ? ((devIdx != null && targetFreqs[devIdx]) ? (detectedFreq - targetFreqs[devIdx]).toFixed(1) : detectedFreq.toFixed(1)) + " Hz"
      : "-- Hz")
    : "";

  // peg layout for this instrument
  const layout = LAYOUTS[instKey];
  const cols = useMemo(() => {
    if (layout) return layout.cols;
    const n = targets.length, mid = Math.ceil(n / 2);
    const left = [], right = [];
    for (let i = mid - 1; i >= 0; i--) left.push(i);
    for (let i = mid; i < n; i++) right.push(i);
    return { left, right };
  }, [layout, targets.length]);
  const topsFor = (side, j) => {
    const t = layout?.tops;
    if (!t) return pegTop(cols[side].length, j);
    const arr = Array.isArray(t) ? t : t[side];
    return arr[Math.min(j, arr.length - 1)];
  };
  const pegTop = (k, j) => (k > 1 ? 12 + (40 * j) / (k - 1) : 30);

  const gi = instKey === "bass4" ? GIBSON_IMAGES.bass : instKey === "guitar6" ? GIBSON_IMAGES.guitar : null;
  const artKey = ART_KEY[TUNER_INSTR[instKey]?.head];
  const artSrc = !gi && artKey ? HEADSTOCK_IMAGES[artKey] : null;

  // peg size + artwork height follow the STAGE so pegs never overlap, stay on
  // the tuners AND never leave the panel: the wide bass/12-string artwork is
  // capped by the stage WIDTH (artwork + both peg columns must fit), the tall
  // guitar one by the stage height.
  // The height is read from the stage element (the flex-1 box), never from
  // .gt-imgs itself — .gt-imgs' height IS the previous artH, so measuring it
  // self-referentially locked in a stale size when iOS collapsed/expanded the
  // URL bar (artwork then spilled over the gauge and the MANUAL/AUTO pill).
  // ResizeObserver ticks are debounced and gated: nothing re-fits while the
  // stage only wobbles by a few pixels (anti-glitch).
  useEffect(() => {
    let raf = 0;
    let ro = null;
    let lastH = 0;
    let lastS = 0;

    const fit = () => {
      raf = 0;
      const stage = imgsRef.current?.parentElement;
      const sw = stage?.clientWidth || 360;
      const sh = stage?.clientHeight || 420;
      if (!stage || sh < 80) return;
      const img = imgsRef.current?.querySelector("img");
      const aspect = img && img.naturalHeight ? img.naturalWidth / img.naturalHeight : 0.55;
      const pegSzFor = (hh) => {
        let ss = Math.min(58, Math.max(30, Math.round(hh * 0.115)));
        ["left", "right"].forEach((side) => {
          const t = layout?.tops
            ? (Array.isArray(layout.tops) ? layout.tops : layout.tops[side])
            : cols[side].map((_, j) => pegTop(cols[side].length, j));
          for (let j = 1; j < t.length; j++) {
            const gap = Math.abs(t[j] - t[j - 1]) / 100 * hh;
            if (gap > 10) ss = Math.min(ss, Math.max(22, Math.round(gap * 0.9)));
          }
        });
        return ss;
      };
      // two passes: artwork height depends on peg width, peg width on artwork height
      let s = pegSzFor(sh);
      let h = sh;
      for (let pass = 0; pass < 2; pass++) {
        const maxH = Math.max(120, Math.round((sw - 2 * (s + 9) - 8) / aspect));
        // no fixed 540px cap: the artwork fills the stage so the tuner fits
        // the screen top-to-bottom with no dead space (user request)
        h = Math.min(sh, maxH);
        s = pegSzFor(h);
      }
      // hysteresis: only apply real changes — kills resize jitter on iOS
      if (Math.abs(h - lastH) > 6 || lastH === 0) setArtH(h);
      if (Math.abs(s - lastS) > 3 || lastS === 0) setPegSz(s);
      lastH = h;
      lastS = s;
    };
    const schedule = () => {
      if (!raf) raf = requestAnimationFrame(() => setTimeout(fit, 90));
    };
    fit();
    const t = setTimeout(fit, 160);
    if (window.ResizeObserver && imgsRef.current?.parentElement) {
      ro = new ResizeObserver(schedule);
      ro.observe(imgsRef.current.parentElement); // the stage — never .gt-imgs itself
    }
    return () => { clearTimeout(t); cancelAnimationFrame(raf); if (ro) ro.disconnect(); };
  }, [instKey, layout, cols.left.length, cols.right.length]);

  // pre-decode every frame on mount / instrument change → first live swap is instant
  useEffect(() => {
    const imEls = imgsRef.current?.querySelectorAll("img") || [];
    imEls.forEach((im) => { if (im.decode) im.decode().catch(() => {}); });
  }, [instKey, tuningId]);

  const pegBtn = (idx, side) => {
    const t = targets[idx];
    if (!t) return null;
    const on = showIdx === idx;
    const col = side === "L" ? cols.left : cols.right;
    const j = col.indexOf(idx);
    const sideStyle = side === "L" ? { left: -(pegSz + 9) } : { right: -(pegSz + 9) };
    return (
      <button
        key={`${side}-${idx}`} onClick={() => tapPeg(idx)}
        className={`gt-peg${on ? " gt-pegOn" : ""}`}
        style={{
          top: `${topsFor(side === "L" ? "left" : "right", j)}%`,
          width: pegSz, height: pegSz, fontSize: Math.round(pegSz * 0.35),
          ...sideStyle,
        }}
        title={`${prettyNote(t.note)}${t.octave}`}
      >
        {prettyNote(t.note)}
      </button>
    );
  };

  return (
    <div className="relative w-full h-full flex flex-col overflow-hidden select-none"
      style={{ background: "#ECEDEF", color: "#1B1F24", WebkitUserSelect: "none", minHeight: 420 }}>
      {/* top bar — Tuner title + instrument pill beside it (reference) + top-right menu */}
      <div style={{ flex: "0 0 auto", display: "flex", alignItems: "center", gap: 12, minHeight: 52, padding: "10px 12px 0" }}>
        <span style={{ fontSize: 20, fontWeight: 800, color: "#111827", letterSpacing: 0.2 }}>Tuner</span>
        <button onClick={() => setSheetOpen(true)} title="Select instrument"
          style={{
            height: 42, padding: "0 16px", border: "none", borderRadius: 9999, background: "#FFFFFF", color: "#111827", fontSize: 14.5, fontWeight: 600,
            display: "flex", alignItems: "center", gap: 6, maxWidth: "56vw", whiteSpace: "nowrap", overflow: "hidden",
            cursor: "pointer", boxShadow: "0 1px 4px rgba(15,23,42,.12)", flex: "0 1 auto",
          }}>
          {(TUNER_INSTR[instKey]?.name || "").replace("-string", " strings")}
          <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round"><path d="m6 9 6 6 6-6" /></svg>
        </button>
        <span style={{ flex: 1 }} />
        <button onClick={() => setSheetOpen(true)} title="Select instrument"
          style={{ width: 38, height: 38, border: "none", background: "transparent", color: "#111827", display: "flex", alignItems: "center", justifyContent: "center", cursor: "pointer", flex: "0 0 auto" }}>
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.6" strokeLinecap="round"><path d="M4 7h16M4 12h16M4 17h16" /></svg>
        </button>
      </div>
      {/* mic hint — FLOATING over the gauge so it can never shift the layout
          (the old in-flow banner appearing/disappearing on every press was the
          pumping/glitching seen in the screen recording). Tap to retry. */}
      {error && (
        <div onClick={() => start()} style={{
          position: "absolute", top: 56, left: 24, right: 24, zIndex: 20,
          background: "#FEF3C7", color: "#92400E", borderRadius: 12, padding: "8px 14px",
          fontSize: 12.5, fontWeight: 600, textAlign: "center", cursor: "pointer",
          boxShadow: "0 4px 14px rgba(15,23,42,.18)", lineHeight: 1.45,
        }}>
          {error}
        </div>
      )}

      {/* gauge panel — pixel-matched to the reference: tapered white arc (no
          ticks, no needle) sweeping ±28.5°, a large mint dome riding the arc
          with a glow segment, compressed -50..+50 labels above the arc, Hz +
          status + STRING inside, ♭/♯ corners; the panel tints maroon
          off-target and green on PERFECT, with a black rim on the light page */}
      <div style={{ flex: "0 0 auto", margin: "0 10px" }}>
        <svg viewBox="0 0 360 174" preserveAspectRatio="xMidYMid meet"
          style={{ display: "block", width: "min(100%, 406px)", height: "auto", margin: "0 auto" }}>
          <defs>
            <radialGradient id="gpgBase" cx="50%" cy="18%" r="95%"><stop offset="0" stopColor="#2A2E2C" /><stop offset=".45" stopColor="#171A18" /><stop offset="1" stopColor="#0B0D0C" /></radialGradient>
            <radialGradient id="gpgRed" cx="50%" cy="18%" r="95%"><stop offset="0" stopColor="#5C2A1C" /><stop offset=".45" stopColor="#34190F" /><stop offset="1" stopColor="#120806" /></radialGradient>
            <radialGradient id="gpgGreen" cx="50%" cy="18%" r="95%"><stop offset="0" stopColor="#3A6B4F" /><stop offset=".45" stopColor="#224A31" /><stop offset="1" stopColor="#0D1B12" /></radialGradient>
            <linearGradient id="gpgDomeG" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stopColor="#C9F9E2" /><stop offset="1" stopColor="#55D9A8" /></linearGradient>
            <linearGradient id="gpgDomeR" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stopColor="#FFB49B" /><stop offset="1" stopColor="#FF5A3C" /></linearGradient>
            <radialGradient id="gtglowG"><stop offset="0" stopColor="#7CEFC8" stopOpacity=".6" /><stop offset="1" stopColor="#7CEFC8" stopOpacity="0" /></radialGradient>
            <radialGradient id="gtglowR"><stop offset="0" stopColor="#FF7A52" stopOpacity=".6" /><stop offset="1" stopColor="#FF7A52" stopOpacity="0" /></radialGradient>
          </defs>
          <rect width="360" height="174" rx="11" fill="url(#gpgBase)" stroke="#0A0A0A" strokeWidth="3.4" />
          <rect width="360" height="174" rx="11" fill="url(#gpgRed)" style={{ opacity: off ? 1 : 0, transition: "opacity .3s ease" }} />
          <rect width="360" height="174" rx="11" fill="url(#gpgGreen)" style={{ opacity: inTune ? 1 : 0, transition: "opacity .3s ease" }} />
          {[-50, -25, 0, 25, 50].map((c) => {
            const lp = gPol((c / 50) * 22, 379);
            return (
              <text key={c} x={lp.x.toFixed(1)} y={(lp.y + 4).toFixed(1)} fontSize="14" fontWeight="600"
                fill={c === 0 ? "#EFF1F3" : "#C7CCD2"} textAnchor="middle">
                {c > 0 ? "+" + c : c}
              </text>
            );
          })}
          <path d={gArc(-28.5, 28.5, 340)} fill="none" stroke="#FAFAFA" strokeWidth="1.3" strokeLinecap="round" />
          <path d={gArc(-22, 22, 340)} fill="none" stroke="#FAFAFA" strokeWidth="2.2" strokeLinecap="round" />
          <path d={gArc(-15, 15, 340)} fill="none" stroke="#FCFDFD" strokeWidth="3.2" strokeLinecap="round" />
          <path d={gArc(-9, 9, 340)} fill="none" stroke="#FFFFFF" strokeWidth="4.2" strokeLinecap="round" />
          <g style={{ transform: `rotate(${needleDeg}deg)`, transformOrigin: "180px 405.6px", transition: "transform .25s cubic-bezier(.3,1.25,.4,1)" }}>
            <path d={gArc(-7.5, 7.5, 340)} fill="none" stroke={glowCol} strokeWidth="5" strokeLinecap="round" opacity={cents === null ? 0 : 0.4} />
            <path d={gArc(-7.5, 7.5, 340)} fill="none" stroke={glowCol} strokeWidth="3" strokeLinecap="round" opacity={cents === null ? 0 : 0.9} />
            <circle cx="180" cy="64" r="11" fill={inTune ? "url(#gtglowG)" : "url(#gtglowR)"} opacity={cents === null ? 0 : 1} />
            <path d="M 170.5 66 C 170.5 58 174 52.5 180 52.5 C 186 52.5 189.5 58 189.5 66 Z" fill={domeFill} opacity={cents === null ? 0 : 1} />
          </g>
          <text x="180" y="98" textAnchor="middle" fontSize="20.5" fontWeight="700" fill="#FFFFFF">{freqText}</text>
          <text x="180" y="123" textAnchor="middle" fontSize="17" fontWeight="800" letterSpacing="1.6" fill={statusFill}>{statusText}</text>
          <text x="180" y="143" textAnchor="middle" fontSize="12.5" letterSpacing="2" fontWeight="600" fill="#9AA1A9">
            {stringLabel}
          </text>
          <text x="28" y="141" fontSize="21" fill="rgba(232,236,240,.8)">♭</text>
          <text x="332" y="142" fontSize="24" fill="rgba(232,236,240,.8)" textAnchor="end">♯</text>
        </svg>
      </div>

      {/* headstock section — NO box outline (reference): the artwork sits
          straight on the page under the gauge with a small breathing gap
          (reference distance), exactly filling the rest of the screen. The
          old expand button and full-page mode were removed (user request). */}
      <div style={{
        position: "relative", display: "flex", alignItems: "center", justifyContent: "center", overflow: "hidden",
        flex: "1 1 auto", minHeight: 0, width: "100%", paddingTop: 14,
      }}>
        <div ref={imgsRef} className="gt-imgs" style={{ position: "relative", height: artH ? `${artH}px` : "min(100%,540px)", display: "flex", alignItems: "center", justifyContent: "center" }}>
          {gi ? (
            <>
              <img src={gi.base} alt={`${instKey === "bass4" ? "bass" : "guitar"} headstock`} decoding="async"
                style={{ height: "100%", width: "auto", display: "block", position: "relative" }} />
              {targets.map((_, i) => gi[String(i)] ? (
                <img key={i} src={gi[String(i)]} alt="" decoding="async"
                  style={{
                    position: "absolute", inset: 0, height: "100%", width: "auto",
                    opacity: showIdx === i ? 1 : 0, transition: "opacity .09s linear", willChange: "opacity",
                  }} />
              ) : null)}
            </>
          ) : artSrc ? (
            <img className="gtoth" src={artSrc} alt={`${TUNER_INSTR[instKey]?.name || instKey} headstock`} decoding="async"
              style={{ height: "100%", maxHeight: "100%", width: "auto", maxWidth: "min(56vw,340px)", objectFit: "contain", display: "block" }} />
          ) : (
            // headstockSVG returns an HTML string AND requires the instrument
            // key — the old no-arg call crashed on violin/cello/mandolin/banjo
            <div className="gtsvg" style={{ height: "96%", width: "100%", display: "flex", alignItems: "center", justifyContent: "center" }}
              dangerouslySetInnerHTML={{ __html: headstockSVG(instKey) }} />
          )}
          {cols.left.map((i) => pegBtn(i, "L"))}
          {cols.right.map((i) => pegBtn(i, "R"))}
        </div>
      </div>

      {/* segmented Manual | Auto pill — single container like the reference */}
      <div style={{ flex: "0 0 auto", display: "flex", justifyContent: "center", padding: "2px 0 12px" }}>
        <div style={{ display: "flex", background: "#AFB4BB", borderRadius: 9999, padding: 3, gap: 2, boxShadow: "0 1px 4px rgba(15,23,42,.14)" }}>
          <button
            onClick={() => {
              if (manualIdx == null) {
                const idx = Math.max(0, Math.ceil(targets.length / 2) - 1);
                setManualIdx(idx);
                prevTargetRef.current = null;
                playTarget(idx);
              }
            }}
            style={{
              padding: "8px 22px", borderRadius: 9999, border: "none", background: manualIdx != null ? "#F7F7F8" : "transparent",
              color: manualIdx != null ? "#111118" : "#3F444B", fontSize: 13, fontWeight: 600, letterSpacing: 0.4, cursor: "pointer",
            }}>
            Manual
          </button>
          <button onClick={() => setManualIdx(null)}
            style={{
              padding: "8px 22px", borderRadius: 9999, border: "none", background: manualIdx == null ? "#F7F7F8" : "transparent",
              color: manualIdx == null ? "#111118" : "#3F444B", fontSize: 13, fontWeight: 600, letterSpacing: 0.4, cursor: "pointer",
            }}>
            Auto
          </button>
        </div>
      </div>

      {/* instrument picker — FULL PAGE (guitar heads), not the old bottom box;
          z-index sits above the full-page heads view (40) and its pill (41) */}
      {sheetOpen && (
        <div style={{ position: "fixed", inset: 0, zIndex: 50, background: "#101013", color: "#E4E4E7", display: "flex", flexDirection: "column", overflow: "hidden" }}>
          {/* header — back · title */}
          <div style={{ flex: "0 0 auto", display: "flex", alignItems: "center", gap: 10, padding: "12px 14px 10px", borderBottom: "1px solid rgba(255,255,255,.08)" }}>
            <button onClick={() => setSheetOpen(false)} aria-label="Back"
              style={{ width: 36, height: 36, borderRadius: 10, border: "none", background: "none", color: "#A1A1AA", display: "flex", alignItems: "center", justifyContent: "center", cursor: "pointer" }}>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M19 12H5" /><path d="m12 19-7-7 7-7" /></svg>
            </button>
            <b style={{ fontSize: 16, fontWeight: 700, flex: 1 }}>Select instrument</b>
            <span style={{ fontSize: 11.5, color: "#71717A", fontWeight: 600 }}>
              {TUNING_FAMILIES.filter((f) => f.key !== "chromatic").reduce((n, f) => n + f.heads.length, 0)} heads
            </span>
          </div>

          {/* heads grid */}
          <div style={{ flex: "1 1 auto", minHeight: 0, overflowY: "auto", WebkitOverflowScrolling: "touch", padding: "12px 12px calc(16px + env(safe-area-inset-bottom))", overscrollBehavior: "contain" }}>
            {TUNING_FAMILIES.filter((f) => f.key !== "chromatic").map((f) => (
              <div key={f.key} style={{ marginBottom: 6 }}>
                <div style={{ fontSize: 11, fontWeight: 700, letterSpacing: 2.5, color: "#71717A", padding: "10px 4px 8px", textTransform: "uppercase" }}>
                  {f.label}
                </div>
                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(148px, 1fr))", gap: 10 }}>
                  {f.heads.map((hd) => {
                    const cur = hd.inst === instKey;
                    const giT = hd.inst === "bass4" ? GIBSON_IMAGES.bass : hd.inst === "guitar6" ? GIBSON_IMAGES.guitar : null;
                    const artT = !giT ? HEADSTOCK_IMAGES[ART_KEY[TUNER_INSTR[hd.inst]?.head]] : null;                    return (
                      <div key={hd.inst}
                        style={{
                          position: "relative", borderRadius: 16, padding: "10px 10px 12px", cursor: "pointer",
                          background: cur ? "rgba(78,205,162,.10)" : "#1C1C21",
                          border: cur ? "1.5px solid #4ECDA2" : "1px solid rgba(255,255,255,.07)",
                        }}
                        onClick={() => switchTuning(hd, hd.tunings[0])}>
                        <div style={{ height: 64, display: "flex", alignItems: "center", justifyContent: "center", marginBottom: 8 }}>
                          {giT ? (
                            <img src={giT.base} alt={hd.fam} style={{ height: "100%", width: "auto" }} />
                          ) : artT ? (
                            <img src={artT} alt={hd.fam} style={{ height: "100%", maxWidth: "72%", objectFit: "contain" }} />
                          ) : (
                            // drawn SVG heads (violin/cello/mandolin/banjo) — scaled thumbnail
                            <div style={{ height: 64, width: "100%", overflow: "hidden", display: "flex", alignItems: "center", justifyContent: "center" }}>
                              <div style={{ transform: "scale(.21)", transformOrigin: "center" }}
                                dangerouslySetInnerHTML={{ __html: headstockSVG(hd.inst) }} />
                            </div>
                          )}
                        </div>
                        <div style={{ fontSize: 13, fontWeight: 700, color: cur ? "#4ECDA2" : "#E4E4E7", display: "flex", alignItems: "center", gap: 6 }}>
                          {(TUNER_INSTR[hd.inst]?.name || hd.fam).replace("-string", " strings")}
                          {cur && <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="#4ECDA2" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"><path d="M20 6 9 17l-5-5" /></svg>}
                        </div>
                        <div style={{ fontSize: 11, color: "#A1A1AA", marginTop: 3 }}>
                          {hd.tunings[0]?.notes.map(prettyNote).join(" ")}
                        </div>
                        {hd.tunings.length > 1 && (
                          <div style={{ display: "flex", flexWrap: "wrap", gap: 5, marginTop: 7 }}>
                            {hd.tunings.map((tn) => (
                              <button key={tn.id}
                                onClick={(e) => { e.stopPropagation(); switchTuning(hd, tn); }}
                                style={{
                                  fontSize: 10, fontWeight: 600, letterSpacing: .3, padding: "3px 8px", borderRadius: 999,
                                  border: "none", cursor: "pointer",
                                  background: hd.inst === instKey && tn.id === tuning?.id ? "#4ECDA2" : "rgba(255,255,255,.09)",
                                  color: hd.inst === instKey && tn.id === tuning?.id ? "#0B0D0C" : "#C7CCD2",
                                }}>
                                {tn.name}
                              </button>
                            ))}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      <style>{`
        .gt-peg{position:absolute;transform:translateY(-50%);border-radius:14px;background:#FFFFFF;border:1px solid rgba(15,23,42,.07);
          color:#1B1F24;font-weight:800;display:flex;align-items:center;justify-content:center;padding:0;cursor:pointer;
          box-shadow:0 2px 5px rgba(15,23,42,.16),0 8px 18px rgba(15,23,42,.10);
          transition:background .12s,color .12s,border-color .12s,box-shadow .12s}
        .gt-pegOn{background:#F05A3C;border-color:#F05A3C;color:#FFFFFF;box-shadow:0 4px 12px rgba(240,90,60,.42),0 2px 5px rgba(240,90,60,.30)}
        @keyframes gtpulse{0%,100%{box-shadow:0 0 0 0 rgba(236,191,97,.42)}50%{box-shadow:0 0 0 10px rgba(236,191,97,0)}}
      `}</style>
    </div>
  );
}
