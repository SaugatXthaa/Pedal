import { useEffect } from "react";

/* Fixed-fit views (tuner, chord library, metronome, songs, messenger) fill
 * "viewport − chrome above − bottom nav" via CSS, not JS pixel heights:
 *
 *   .fit-h (index.css):
 *     height: calc(100vh  - var(--fit-top) - var(--fit-bottom));  // old iOS/Android
 *     height: calc(100dvh - var(--fit-top) - var(--fit-bottom));  // dynamic bar
 *
 * This hook only measures the two OFFSETS and writes them as CSS vars on
 * :root. That is what kills the iOS glitching: `100dvh` tracks Safari's
 * collapsing URL bar natively and smoothly, while the offsets are constants
 * (they change only on rotation / tab switch / nav visibility) — so nothing
 * re-measures while the user scrolls. JS pixel heights chased the moving
 * viewport on every resize frame and made the container flicker.
 *
 * Offsets are re-measured on mount, on dep change (tab/view switch), on two
 * settle ticks (webfonts / images shifting the sticky header), on width
 * changes (rotation) and on height shifts larger than 120 px (real viewport
 * mode switch) — never on the ~60-90 px URL-bar drift. */
const HEIGHT_EPSILON = 120;

export function useFitHeight(ref, dep) {
  useEffect(() => {
    let raf = 0;
    let timer = 0;
    let lastInnerH = 0;
    let lastInnerW = 0;
    const root = document.documentElement;

    const compute = () => {
      const el = ref.current;
      if (!el || !el.isConnected) return;
      const rect = el.getBoundingClientRect();
      const nav = Array.from(document.querySelectorAll("nav")).find((n) =>
        String(n.className || "").includes("fixed")
      );
      const navVisible = nav && getComputedStyle(nav).display !== "none";
      const navH = navVisible ? nav.getBoundingClientRect().height : 0;
      const top = Math.max(0, Math.round(rect.top));
      const bottom = navVisible ? Math.round(navH) : 0;
      const prevTop = parseInt(root.style.getPropertyValue("--fit-top") || "0", 10);
      const prevBottom = parseInt(root.style.getPropertyValue("--fit-bottom") || "0", 10);
      if (top > 0 && top !== prevTop) root.style.setProperty("--fit-top", `${top}px`);
      if (bottom !== prevBottom) root.style.setProperty("--fit-bottom", `${bottom}px`);
      lastInnerH = window.innerHeight;
      lastInnerW = window.innerWidth;
    };

    const schedule = () => {
      if (raf) return;
      raf = requestAnimationFrame(() => {
        raf = 0;
        // width change = rotation/split view → re-measure; height-only drift
        // (URL bar) → ignore unless it is a real mode switch (> 120 px)
        const dH = Math.abs(window.innerHeight - lastInnerH);
        const dW = Math.abs(window.innerWidth - lastInnerW);
        if (lastInnerH === 0 || dW > 2 || dH > HEIGHT_EPSILON) {
          clearTimeout(timer);
          timer = setTimeout(compute, 250);
        }
      });
    };

    compute();
    lastInnerH = window.innerHeight;
    lastInnerW = window.innerWidth;
    // settle ticks: webfont swap / images can resize the sticky header
    const t1 = setTimeout(compute, 200);
    const t2 = setTimeout(compute, 700);
    window.addEventListener("resize", schedule);
    window.addEventListener("orientationchange", schedule);
    let ro;
    if (window.ResizeObserver) {
      ro = new ResizeObserver(schedule);
      ro.observe(document.body);
    }
    return () => {
      cancelAnimationFrame(raf);
      clearTimeout(timer);
      clearTimeout(t1);
      clearTimeout(t2);
      window.removeEventListener("resize", schedule);
      window.removeEventListener("orientationchange", schedule);
      if (ro) ro.disconnect();
    };
  }, [ref, dep]);
}
