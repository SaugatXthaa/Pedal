package com.scriptura.metropulse.ui.theory

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.ui.ScBibleIcon
import com.scriptura.metropulse.ui.ScGuitarIcon
import com.scriptura.metropulse.ui.ScHomeIcon
import com.scriptura.metropulse.ui.ScSongsIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/* ═══════════════════════════════════════════════════════════════════════
 * MUSIC THEORY — "HARMONIC SPATIAL STUDIO" (v1.65.0)
 *
 * The old Music Theory page was removed entirely and rebuilt from the
 * user's master spec, same to same, one unified screen (no ear-training
 * tab — Ear Training keeps its own Quick Access tile):
 *
 *   1. Top bar — back arrow, "Music Theory / Harmonic Spatial Studio",
 *      and the 34 dp constellation button that flips the studio's own
 *      Obsidian-dark ↔ Warm-Alabaster themes.
 *   2. ROOT KEY — 12 chromatic pills; tapping re-keys the whole dashboard
 *      and auditions the active voicing in the new key.
 *   3. HOLOGRAPHIC CIRCLE OF FIFTHS ORB — dual-ring canvas (12 majors at
 *      85 dp, 12 relative minors at 55 dp), ambient gold glow, radial
 *      wedges, the active chord's constellation polygon, tap-any-node
 *      selection, and the exact key-signature readout underneath.
 *   4. SCALE MODES & ENERGY NODES — all 11 modes, Triads|7ths toggle,
 *      W/H/m3/A2 pattern line, and dual-halo nodes for every degree that
 *      play the diatonic chord and write it into the sequencer slot.
 *   5. TACTILE 3D GLASS SCALE DECK — Piano (2-tier glass keyboard) /
 *      Guitar (E4-B3-G3-D3-A2-E2) / Bass (G2-D2-A1-E1) / Uke
 *      (A4-E4-C4-G4 re-entrant), fret-span badge, position dots, gold
 *      root / chord-tone / frosted scale-tone markers, tap to hear.
 *   6. CHORD SYNTHESIS & INTERVAL TELEMETRY — Block/Strum/Arp articulation
 *      chip, the true Circle-of-Fifths relative chord chip, the live
 *      dual-sine harmonic waveform + 28 spectrum bars, the 2×2 voicing
 *      pills, the 4-slot Roman-numeral progression looper (I-V-vi-IV,
 *      ii-V-I presets, 680 ms per beat) and the 8 colour-coded interval
 *      rows that highlight the active chord.
 *   7. Bottom nav — Home / Bible / Songs / Guitar with the gold-glow
 *      Guitar pill.
 *
 * Audio is the spec's additive voice (f = 440·2^((m−69)/12), partials
 * 1/0.25/0.08, 14 ms attack, exp decay 2.2/2.8, staggered per style) over
 * the app's native engines — no WebView, no third-party wrapper, and no
 * paywall anywhere (standing user request).
 * ═══════════════════════════════════════════════════════════════════════ */

/* ── theme tokens (spec §2, exact hexes) ─────────────────────────────── */

data class TheoryPalette(
    val canvas: Color,
    val card: Color,
    val border: Color,
    val pill: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentGlow: Color,      // ambient glow fill (rgba 0.30 dark / 0.20 light)
    val orbGlowAlpha: Float,    // the orb's radial wash (0.26 dark / 0.18 light)
    val onAccent: Color,
    val pianoWhiteTop: Color,
    val pianoWhiteBottom: Color,
    val pianoBlackTop: Color,
    val pianoBlackBottom: Color,
    val fretboard: Color,
    val fretWire: Color,
    val perfect: Color,
    val consonant: Color,
    val dissonant: Color,
)

private val DarkStudio = TheoryPalette(
    canvas = Color(0xFF0B101B), card = Color(0xFF131B2E), border = Color(0xFF232F4B),
    pill = Color(0xFF172036), text = Color(0xFFF8FAFC), muted = Color(0xFF94A3B8),
    accent = Color(0xFFEAB308), accentGlow = Color(0xFFEAB308).copy(alpha = 0.30f),
    orbGlowAlpha = 0.26f, onAccent = Color(0xFF0B101B),
    pianoWhiteTop = Color(0xFF28334A), pianoWhiteBottom = Color(0xFF192234),
    pianoBlackTop = Color(0xFF1E273B), pianoBlackBottom = Color(0xFF0E1422),
    fretboard = Color(0xFF151E30), fretWire = Color(0xFF475569),
    perfect = Color(0xFFEAB308), consonant = Color(0xFF06B6D4), dissonant = Color(0xFFEF4444),
)

private val LightStudio = TheoryPalette(
    canvas = Color(0xFFF8F5EE), card = Color(0xFFFFFDF9), border = Color(0xFFE4DCCB),
    pill = Color(0xFFF1ECE1), text = Color(0xFF18181B), muted = Color(0xFF64748B),
    accent = Color(0xFFD97706), accentGlow = Color(0xFFD97706).copy(alpha = 0.20f),
    orbGlowAlpha = 0.18f, onAccent = Color(0xFFFFFFFF),
    pianoWhiteTop = Color(0xFFFFFFFF), pianoWhiteBottom = Color(0xFFEDE6D6),
    pianoBlackTop = Color(0xFF475569), pianoBlackBottom = Color(0xFF1E293B),
    fretboard = Color(0xFFEFE8D8), fretWire = Color(0xFF94A3B8),
    perfect = Color(0xFFD97706), consonant = Color(0xFF0284C7), dissonant = Color(0xFFDC2626),
)

/* ── small shared pieces ─────────────────────────────────────────────── */

private data class ProgSlot(val degree: Int, val qualityId: String)

@Composable
private fun SectionLabel(title: String, p: TheoryPalette) = Text(
    title.uppercase(),
    color = p.muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
    letterSpacing = 1.sp, fontFamily = ScBody,
)

@Composable
private fun GlassCard(p: TheoryPalette, radius: Int = 14, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius.dp))
            .background(p.card)
            .border(1.dp, p.border, RoundedCornerShape(radius.dp))
            .padding(10.dp),
    ) { content() }

@Composable
private fun Pill(
    text: String, selected: Boolean, p: TheoryPalette,
    modifier: Modifier = Modifier, small: Boolean = false,
    sub: String? = null, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(if (small) 8.dp else 20.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) p.accent else p.pill)
            .border(1.dp, if (selected) p.accent else p.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = if (small) 8.dp else 12.dp, vertical = if (small) 5.dp else 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            color = if (selected) p.onAccent else p.text,
            fontSize = if (small) 9.sp else 12.sp, fontWeight = FontWeight.SemiBold,
            fontFamily = ScBody, maxLines = 1,
        )
        if (sub != null) Text(sub, color = if (selected) p.onAccent.copy(alpha = 0.8f) else p.muted, fontSize = 8.sp, fontFamily = ScBody)
    }
}

/* ═══════════════════════════════════════════════════════════════════════
 * THE SCREEN
 * ═══════════════════════════════════════════════════════════════════════ */

@Composable
fun TheoryStudioScreen(
    engine: MetronomeEngine,
    settings: SettingsStore,
    onNav: (String) -> Unit,
) {
    ScBackHandler(enabled = true) { onNav("guitar") }
    val scope = rememberCoroutineScope()
    val audio = remember { TheoryAudio(engine, scope) }
    val p = if (settings.getString("theory_theme") == "light") LightStudio else DarkStudio

    var dark by remember { mutableStateOf(settings.getString("theory_theme") != "light") }
    var rootPc by remember { mutableIntStateOf(0) }
    var modeIdx by remember { mutableIntStateOf(TheoryEngine.NATURAL_MINOR_IDX) }
    var sevenths by remember { mutableStateOf(false) }
    var selectedDegree by remember { mutableIntStateOf(0) }
    var qualityOverride by remember { mutableStateOf<TheoryEngine.ChordQuality?>(null) }
    var instrumentIdx by remember { mutableIntStateOf(0) }        // Piano | Guitar | Bass | Uke
    var artIdx by remember { mutableIntStateOf(0) }               // Block | Strum | Arp
    var spanIdx by remember { mutableIntStateOf(0) }
    var slots by remember { mutableStateOf(listOf<ProgSlot?>(null, null, null, null)) }
    var selectedSlot by remember { mutableIntStateOf(0) }
    var playingSlot by remember { mutableStateOf<Int?>(null) }
    var looping by remember { mutableStateOf(false) }

    val mode = TheoryEngine.MODES[modeIdx]
    val flats = TheoryEngine.usesFlats(rootPc, mode)
    val diatonic = TheoryEngine.diatonicChords(rootPc, mode, sevenths, flats)
    val activeChord = TheoryEngine.ChordRef(
        diatonic[selectedDegree % diatonic.size].chordRootPc,
        qualityOverride ?: diatonic[selectedDegree % diatonic.size].quality,
    )
    val relative = TheoryEngine.relativeChord(activeChord)
    val art = ChordPlaybackStyle.entries[artIdx]
    val instrument = if (instrumentIdx == 0) null else TheoryEngine.STRING_INSTRUMENTS[instrumentIdx - 1]
    val span = TheoryEngine.FRET_SPANS[spanIdx]
    val scalePcs = TheoryEngine.scalePcs(rootPc, mode)
    val chordPcs = activeChord.quality.intervals.map { (activeChord.rootPc + it).mod(12) }.toSet()

    fun playChord(ref: TheoryEngine.ChordRef) = audio.play(ref.midis(60), art)
    fun playActive() = playChord(activeChord)
    fun playMidi(midi: Int) = audio.play(listOf(midi), art)

    // ── the 4-slot looper: 680 ms per beat in the active articulation ──
    LaunchedEffect(looping) {
        if (!looping) { playingSlot = null; return@LaunchedEffect }
        while (isActive) {
            val filled = slots.withIndex().filter { it.value != null }
            if (filled.isEmpty()) { playingSlot = null; delay(400); continue }
            for ((i, slot) in filled) {
                if (!isActive) break
                playingSlot = i
                val m = TheoryEngine.MODES[modeIdx]
                val ref = TheoryEngine.ChordRef(
                    (rootPc + m.steps[slot!!.degree % m.steps.size]).mod(12),
                    TheoryEngine.qualityById(slot.qualityId),
                )
                audio.play(ref.midis(60), ChordPlaybackStyle.entries[artIdx])
                delay(680)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(p.canvas)) {
        /* ── 1. top navigation bar ──────────────────────────────────── */
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("←", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                fontFamily = ScBody, modifier = Modifier.clickable { onNav("guitar") })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Music Theory", color = p.text, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold, fontFamily = ScDisplay)
                Text("Harmonic Spatial Studio", color = p.muted, fontSize = 11.sp, fontFamily = ScBody)
            }
            // 34 dp glass button — the 5-node constellation flips the theme
            Box(
                Modifier.size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.card)
                    .border(1.dp, p.accent, RoundedCornerShape(10.dp))
                    .clickable {
                        dark = !dark
                        settings.putString("theory_theme", if (dark) "dark" else "light")
                    },
                contentAlignment = Alignment.Center,
            ) { ConstellationIcon(p.accent, dark) }
        }

        /* ── scrollable studio ──────────────────────────────────────── */
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            /* ── 2. root key selector strip ─────────────────────────── */
            SectionLabel("Root Key", p)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (0..11).forEach { pc ->
                    val label = TheoryEngine.noteName(pc, flats)
                    Box(
                        Modifier.size(width = 30.dp, height = 28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (pc == rootPc) p.accent else p.pill)
                            .border(1.dp, if (pc == rootPc) p.accent else p.border, RoundedCornerShape(8.dp))
                            .clickable {
                                rootPc = pc
                                playActive()   // audition the voicing in the new key
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (pc == rootPc) p.onAccent else p.text,
                            fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                    }
                }
            }

            /* ── 3. holographic circle of fifths orb ────────────────── */
            SectionLabel("Holographic Circle of Fifths Orb", p)
            CircleOfFifthsOrb(
                p, rootPc, modeIdx, relative, chordPcs, flats,
                onTapMajor = { idx ->
                    rootPc = TheoryEngine.COF_MAJOR_PCS[idx]
                    modeIdx = TheoryEngine.MAJOR_IDX
                    qualityOverride = null; selectedDegree = 0
                    playActive()
                },
                onTapMinor = { idx ->
                    rootPc = TheoryEngine.COF_MINOR_ROOT_PCS[idx]
                    modeIdx = TheoryEngine.NATURAL_MINOR_IDX
                    qualityOverride = null; selectedDegree = 0
                    playActive()
                },
            )
            Text(
                TheoryEngine.signatureText(rootPc, mode),
                color = p.muted, fontSize = 11.sp, fontFamily = ScBody,
                modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )

            /* ── 4. scale modes & energy nodes ──────────────────────── */
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Scale Modes & Energy Nodes", p)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(p.pill)
                        .border(1.dp, p.border, RoundedCornerShape(8.dp)).padding(2.dp),
                ) {
                    listOf(false to "Triads", true to "7ths").forEach { (v, label) ->
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(if (sevenths == v) p.accent else Color.Transparent)
                                .clickable {
                                    sevenths = v
                                    qualityOverride = null
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(label, color = if (sevenths == v) p.onAccent else p.muted,
                                fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TheoryEngine.MODES.forEachIndexed { idx, m ->
                    Pill(m.name, idx == modeIdx, p) {
                        modeIdx = idx
                        qualityOverride = null
                        if (selectedDegree >= m.steps.size) selectedDegree = 0
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pattern", color = p.muted, fontSize = 9.sp, fontFamily = ScBody)
                Spacer(Modifier.width(8.dp))
                Text(mode.pattern, color = p.text, fontSize = 9.5.sp, fontWeight = FontWeight.Medium, fontFamily = ScBody)
            }
            // dual-halo energy nodes — one per scale degree
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                diatonic.forEach { node ->
                    val selected = node.degree == selectedDegree && qualityOverride == null
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(42.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) p.accentGlow else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (selected) p.accent else p.border,
                                    RoundedCornerShape(50),
                                )
                                .clickable {
                                    selectedDegree = node.degree
                                    qualityOverride = null
                                    playChord(TheoryEngine.ChordRef(node.chordRootPc, node.quality))
                                    // write into the selected sequencer slot
                                    slots = slots.toMutableList().also {
                                        it[selectedSlot] = ProgSlot(node.degree, node.quality.id)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(32.dp).clip(RoundedCornerShape(50))
                                    .background(if (selected) p.accent else p.pill)
                                    .border(
                                        1.dp,
                                        if (selected) p.accent else p.border,
                                        RoundedCornerShape(50),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    node.symbol, color = if (selected) p.onAccent else p.text,
                                    fontSize = if (node.symbol.length > 4) 7.5.sp else 9.sp,
                                    fontWeight = FontWeight.SemiBold, fontFamily = ScBody, maxLines = 1,
                                )
                            }
                        }
                        Text(node.numeral, color = p.muted, fontSize = 8.5.sp, fontFamily = ScBody)
                    }
                }
            }

            /* ── 5. tactile 3D glass scale deck ─────────────────────── */
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Tactile 3D Glass Scale Deck", p)
                Spacer(Modifier.weight(1f))
                if (instrument != null) {
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(p.pill).border(1.dp, p.accent, RoundedCornerShape(8.dp))
                            .clickable { spanIdx = (spanIdx + 1) % TheoryEngine.FRET_SPANS.size }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(TheoryEngine.spanLabel(span), color = p.accent, fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(p.pill)
                        .border(1.dp, p.border, RoundedCornerShape(10.dp)).padding(2.dp),
                ) {
                    listOf("Piano", "Guitar", "Bass", "Uke").forEachIndexed { idx, label ->
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (instrumentIdx == idx) p.accent else Color.Transparent)
                                .clickable {
                                    instrumentIdx = idx
                                    // spec: piano defaults Block, strings default Strum
                                    artIdx = if (idx == 0) 0 else 1
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(label, color = if (instrumentIdx == idx) p.onAccent else p.muted,
                                fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                        }
                    }
                }
            }
            ScaleDeck(
                p, instrument, span, rootPc, mode, flats, scalePcs, chordPcs, art,
                onPlay = { playMidi(it) },
            )

            /* ── 6. chord synthesis & interval telemetry ────────────── */
            GlassCard(p) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("CHORD SYNTHESIS", color = p.muted, fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, fontFamily = ScBody)
                            Spacer(Modifier.weight(1f))
                            Box(
                                Modifier.clip(RoundedCornerShape(6.dp))
                                    .background(p.pill).border(1.dp, p.border, RoundedCornerShape(6.dp))
                                    .clickable {
                                        artIdx = (artIdx + 1) % ChordPlaybackStyle.entries.size
                                        playActive()   // audition in the new articulation
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            ) {
                                Text(art.label, color = p.accent, fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                            }
                        }
                        HarmonicWaveform(p, activeChord)
                        // 2×2 chord voicing pills
                        TheoryEngine.pills(sevenths).chunked(2).forEach { rowPills ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowPills.forEach { q ->
                                    val selected = activeChord.quality.id == q.id
                                    Column(
                                        Modifier.weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) p.accentGlow else p.pill)
                                            .border(
                                                1.dp,
                                                if (selected) p.accent else p.border,
                                                RoundedCornerShape(10.dp),
                                            )
                                            .clickable {
                                                qualityOverride = q
                                                playChord(TheoryEngine.ChordRef(activeChord.rootPc, q))
                                            }
                                            .padding(vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            TheoryEngine.noteName(activeChord.rootPc, flats) + q.pillSuffix,
                                            color = if (selected) p.accent else p.text,
                                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody,
                                        )
                                        Text(q.formula, color = p.muted, fontSize = 8.sp, fontFamily = ScBody)
                                    }
                                }
                                if (rowPills.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        // relative-chord chip
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.clip(RoundedCornerShape(6.dp))
                                    .background(p.pill).border(1.dp, p.accent, RoundedCornerShape(6.dp))
                                    .clickable { playChord(relative) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    "Rel: " + TheoryEngine.chordSymbol(relative, flats),
                                    color = p.accent, fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                                    fontFamily = ScBody,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                        }
                        // progression builder + looper
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "I-V-vi-IV" to listOf(0, 4, 5, 3),
                                "ii-V-I" to listOf(1, 4, 0),
                            ).forEach { (label, degrees) ->
                                Pill(label, false, p, small = true) {
                                    slots = List(4) { i ->
                                        degrees.getOrNull(i)?.let { d ->
                                            val dia = TheoryEngine.diatonicAt(rootPc, mode, sevenths, d, flats)
                                            ProgSlot(d, dia.quality.id)
                                        }
                                    }
                                    selectedSlot = 0
                                }
                            }
                            Pill(if (looping) "Stop" else "Loop", looping, p, small = true) {
                                looping = !looping
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            slots.forEachIndexed { i, slot ->
                                val label = slot?.let {
                                    TheoryEngine.numeralFor(it.degree, TheoryEngine.qualityById(it.qualityId))
                                } ?: "—"
                                Column(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                playingSlot == i -> p.accentGlow
                                                selectedSlot == i -> p.pill
                                                else -> p.pill
                                            }
                                        )
                                        .border(
                                            1.dp,
                                            when {
                                                playingSlot == i -> p.accent
                                                selectedSlot == i -> p.accent
                                                else -> p.border
                                            },
                                            RoundedCornerShape(8.dp),
                                        )
                                        .clickable { selectedSlot = i }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(label, color = if (playingSlot == i) p.accent else p.text,
                                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                                    Text("${i + 1}", color = p.muted, fontSize = 7.5.sp, fontFamily = ScBody)
                                }
                            }
                        }
                    }
                    // right column — interval telemetry
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("INTERVAL TELEMETRY", color = p.muted, fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, fontFamily = ScBody)
                        val chordIntervals = activeChord.quality.intervals
                        TheoryEngine.TELEMETRY.forEach { row ->
                            val active = row.semitones in chordIntervals
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(width = 22.dp, height = 14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            when (row.kind) {
                                                TheoryEngine.Kind.PERFECT -> p.perfect
                                                TheoryEngine.Kind.CONSONANT -> p.consonant
                                                TheoryEngine.Kind.DISSONANT -> p.dissonant
                                            }
                                        ),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    row.abbr,
                                    color = p.text.copy(alpha = if (active) 1f else 0.45f),
                                    fontSize = 9.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    fontFamily = ScBody,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    row.quality,
                                    color = p.muted.copy(alpha = if (active) 1f else 0.55f),
                                    fontSize = 8.5.sp, fontFamily = ScBody, maxLines = 1,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "• ${row.semitones}st",
                                    color = p.text.copy(alpha = if (active) 1f else 0.45f),
                                    fontSize = 8.5.sp, fontFamily = ScBody,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        /* ── 7. bottom navigation bar ───────────────────────────────── */
        Row(
            Modifier.fillMaxWidth().background(p.card)
                .border(1.dp, p.border).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf<Triple<String, String, @Composable (Modifier, Color) -> Unit>>(
                Triple("Home", "daily") { m, c -> ScHomeIcon(m, c) },
                Triple("Bible", "read") { m, c -> ScBibleIcon(m, c) },
                Triple("Songs", "songs") { m, c -> ScSongsIcon(m, c) },
                Triple("Guitar", "guitar") { m, c -> ScGuitarIcon(m, c) },
            ).forEach { (label, id, icon) ->
                val isGuitar = id == "guitar"
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (isGuitar) {
                        // the active Guitar tab inside its gold-glow pill
                        Column(
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .background(p.accentGlow)
                                .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                                .clickable { onNav(id) }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            icon(Modifier.size(18.dp), p.accent)
                            Text(label, color = p.accent, fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold, fontFamily = ScBody)
                        }
                    } else {
                        Column(
                            Modifier.clickable { onNav(id) }.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            icon(Modifier.size(18.dp), p.muted)
                            Text(label, color = p.muted, fontSize = 9.sp, fontFamily = ScBody)
                        }
                    }
                }
            }
        }
    }
}

/* ── the 5-node constellation theme-toggle icon ─────────────────────── */

@Composable
private fun ConstellationIcon(accent: Color, dark: Boolean) {
    val nodes = listOf(
        0.24f to 0.26f, 0.74f to 0.18f, 0.86f to 0.62f, 0.42f to 0.52f, 0.30f to 0.84f,
    )
    val links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 3 to 0, 3 to 1)
    Canvas(Modifier.size(18.dp)) {
        val pts = nodes.map { Offset(it.first * size.width, it.second * size.height) }
        links.forEach { (a, b) ->
            drawLine(accent.copy(alpha = 0.65f), pts[a], pts[b], 1.2.dp.toPx(), cap = StrokeCap.Round)
        }
        pts.forEach { drawCircle(accent, 1.6.dp.toPx(), it) }
    }
}

/* ── 3. the holographic circle of fifths orb ────────────────────────── */

@Composable
private fun CircleOfFifthsOrb(
    p: TheoryPalette,
    rootPc: Int,
    modeIdx: Int,
    relative: TheoryEngine.ChordRef,
    chordPcs: Set<Int>,
    flats: Boolean,
    onTapMajor: (Int) -> Unit,
    onTapMinor: (Int) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    // fresh callbacks inside the gesture lambdas (the pointerInput block
    // captures the FIRST composition otherwise — stale articulation etc.)
    val tapMajor by rememberUpdatedState(onTapMajor)
    val tapMinor by rememberUpdatedState(onTapMinor)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.size(216.dp).pointerInput(Unit) {
                detectTapGestures { point ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val dx = point.x - c.x
                    val dy = point.y - c.y
                    val r = hypot(dx, dy)
                    val deg = (atan2(dy, dx) * 180 / PI + 90 + 15).mod(360.0)
                    val idx = (deg / 30).toInt().mod(12)
                    val outerPx = 85.dp.toPx()
                    val innerPx = 55.dp.toPx()
                    if (abs(r - outerPx) < 16.dp.toPx()) tapMajor(idx)
                    else if (abs(r - innerPx) < 14.dp.toPx()) tapMinor(idx)
                }
            },
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            fun node(angleDeg: Int, radiusDp: Float) = Offset(
                c.x + radiusDp * cos((angleDeg - 90) * PI / 180).toFloat(),
                c.y + radiusDp * sin((angleDeg - 90) * PI / 180).toFloat(),
            )

            // ambient golden wash
            drawCircle(
                Brush.radialGradient(
                    listOf(p.accent.copy(alpha = p.orbGlowAlpha), Color.Transparent),
                    center = c, radius = size.minDimension / 2f,
                ),
                radius = size.minDimension / 2f, center = c,
            )
            // concentric rings + 12 radial wedge dividers
            listOf(0.46f, 0.33f, 0.21f).forEach { f ->
                drawCircle(p.border.copy(alpha = 0.8f), f * size.minDimension, c, style = Stroke(1.dp.toPx()))
            }
            for (i in 0 until 12) {
                val a = ((i * 30) - 90) * PI / 180
                drawLine(
                    p.border.copy(alpha = 0.8f),
                    Offset(c.x + 0.21f * size.minDimension * cos(a).toFloat(), c.y + 0.21f * size.minDimension * sin(a).toFloat()),
                    Offset(c.x + 0.46f * size.minDimension * cos(a).toFloat(), c.y + 0.46f * size.minDimension * sin(a).toFloat()),
                    1.dp.toPx(),
                )
            }
            // constellation polygon — the active chord's pitch classes
            val tones = chordPcs.sorted()
            if (tones.size >= 2) {
                val poly = tones.map { pc -> node(-90 + pc * 30, 0.155f * size.minDimension) }
                poly.forEachIndexed { i, a ->
                    drawLine(p.accent.copy(alpha = 0.8f), a, poly[(i + 1) % poly.size], 1.8.dp.toPx(), cap = StrokeCap.Round)
                }
                poly.forEach { drawCircle(p.accent, 3.5.dp.toPx(), it) }
            }
            // the 12 outer major keys + 12 inner relative minors
            TheoryEngine.COF_MAJORS.forEachIndexed { i, name ->
                val pos = node(i * 30, 85f)
                val isRoot = modeIdx == TheoryEngine.MAJOR_IDX && rootPc == TheoryEngine.COF_MAJOR_PCS[i]
                val isRel = !TheoryEngine.relativeIsMinor(relative.quality) && relative.rootPc == TheoryEngine.COF_MAJOR_PCS[i]
                drawCircle(if (isRoot) p.accent else if (isRel) p.accentGlow else p.pill, 13.5.dp.toPx(), pos)
                drawCircle(
                    if (isRoot) p.accent else if (isRel) p.accent else p.border,
                    13.5.dp.toPx(), pos, style = Stroke(if (isRel) 2.dp.toPx() else 1.dp.toPx()),
                )
                val style = TextStyle(
                    color = if (isRoot) p.onAccent else p.text,
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                )
                val layout = measurer.measure(name, style)
                drawText(layout, topLeft = pos - Offset(layout.size.width / 2f, layout.size.height / 2f))
            }
            TheoryEngine.COF_MINORS.forEachIndexed { i, name ->
                val pos = node(i * 30, 55f)
                val isRoot = modeIdx != TheoryEngine.MAJOR_IDX && rootPc == TheoryEngine.COF_MINOR_ROOT_PCS[i]
                val isRel = TheoryEngine.relativeIsMinor(relative.quality) && relative.rootPc == TheoryEngine.COF_MINOR_ROOT_PCS[i]
                drawCircle(if (isRoot) p.accent else if (isRel) p.accentGlow else p.card, 12.dp.toPx(), pos)
                drawCircle(
                    if (isRoot) p.accent else if (isRel) p.accent else p.border,
                    12.dp.toPx(), pos, style = Stroke(if (isRel) 2.dp.toPx() else 1.dp.toPx()),
                )
                val style = TextStyle(
                    color = if (isRoot) p.onAccent else p.muted,
                    fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                )
                val layout = measurer.measure(name, style)
                drawText(layout, topLeft = pos - Offset(layout.size.width / 2f, layout.size.height / 2f))
            }
        }
    }
}

/* ── 4. live harmonic waveform + spectrum bars ──────────────────────── */

@Composable
private fun HarmonicWaveform(p: TheoryPalette, chord: TheoryEngine.ChordRef) {
    val transition = rememberInfiniteTransition(label = "harmonics")
    val phase by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2600, easing = LinearEasing)),
        label = "phase",
    )
    // visual frequency RATIOS from the real chord tones (root-normalised)
    val ratios = remember(chord) {
        val base = TheoryEngine.hz(60 + (chord.rootPc - 60).mod(12))
        chord.quality.intervals.map { iv ->
            (TheoryEngine.hz(60 + (chord.rootPc - 60).mod(12) + iv) / base).toFloat()
        }
    }
    Canvas(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(10.dp)).background(p.pill)) {
        val amp = 0.30f * size.height
        val baseline = size.height / 2f
        val wsum = ratios.size
        val ph = phase * 2f * PI.toFloat()
        // dual intersecting golden waves
        for (wave in 0..1) {
            val shift = if (wave == 0) 0f else PI.toFloat() / 2f
            val alpha = if (wave == 0) 0.95f else 0.5f
            val step = 2
            var prev = Offset(0f, baseline)
            var x = 0f
            while (x <= size.width) {
                val u = x / size.width * 2f * PI.toFloat()
                var y = 0f
                ratios.forEachIndexed { i, r -> y += sin(r * u + ph + shift + i) / (i + 1) }
                y = baseline + (y / wsum) * amp * (if (wave == 0) 1f else 0.72f)
                val cur = Offset(x, y)
                if (x > 0) drawLine(p.accent.copy(alpha = alpha), prev, cur, 1.8.dp.toPx(), cap = StrokeCap.Round)
                prev = cur
                x += step
            }
        }
        // 28 animated spectrum bars along the baseline
        val bars = 28
        val bw = size.width / bars
        for (k in 0 until bars) {
            val energy = abs(sin(k * 0.55f + ph)) * cos(k / (bars - 1f) * PI.toFloat() * 0.35f)
            val h = (0.10f + 0.55f * energy) * size.height * 0.62f
            drawRoundRect(
                p.accent.copy(alpha = 0.45f),
                topLeft = Offset(k * bw + bw * 0.25f, baseline - h / 2f),
                size = androidx.compose.ui.geometry.Size(bw * 0.5f, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/* ── 5. the tactile 3D glass scale deck ─────────────────────────────── */

@Composable
private fun ScaleDeck(
    p: TheoryPalette,
    instrument: TheoryEngine.Instrument?,
    span: IntRange,
    rootPc: Int,
    mode: TheoryEngine.ScaleMode,
    flats: Boolean,
    scalePcs: Set<Int>,
    chordPcs: Set<Int>,
    art: ChordPlaybackStyle,
    onPlay: (Int) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.fillMaxWidth()
            .shadow(8.dp, shape)
            .clip(shape)
            .background(p.fretboard)
            .border(1.dp, p.border, shape)
            .height(98.dp),
    ) {
        if (instrument == null) {
            GlassPianoDeck(p, rootPc, mode, flats, chordPcs, onPlay)
        } else {
            GlassFretDeck(p, instrument, span, rootPc, flats, scalePcs, chordPcs, mode, onPlay)
        }
    }
}

/** Two-tier 3D glass keyboard: frosted scale keys below, raised 2+3
 *  accidental keys above; chord-tone accidentals glow warm gold. */
@Composable
private fun GlassPianoDeck(
    p: TheoryPalette,
    rootPc: Int,
    mode: TheoryEngine.ScaleMode,
    flats: Boolean,
    chordPcs: Set<Int>,
    onPlay: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val n = mode.steps.size
        val keyW = maxWidth / n
        // accidental groups: the chromatic notes inside each gap between
        // consecutive scale steps ("2+3" for the seven-note modes)
        val groups = mutableListOf<Triple<Int, List<Int>, Dp>>() // keyIdx, offsets, x
        for (i in 0 until n - 1) {
            val gap = mode.steps[i + 1] - mode.steps[i]
            if (gap > 1) {
                val offs = (1 until gap).map { mode.steps[i] + it }
                groups.add(Triple(i, offs, (keyW * (i + 1)) - 14.dp))
            }
        }
        // bottom tier — the scale keys
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(58.dp),
        ) {
            mode.steps.forEachIndexed { i, step ->
                val pc = (rootPc + step).mod(12)
                val isRoot = i == 0
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(
                            if (isRoot) Brush.verticalGradient(listOf(p.accent, p.accent.copy(alpha = 0.85f)))
                            else Brush.verticalGradient(listOf(p.pianoWhiteTop, p.pianoWhiteBottom))
                        )
                        .border(0.5.dp, p.border)
                        .clickable { onPlay(60 + rootPc + step) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        TheoryEngine.noteName(pc, flats),
                        color = if (isRoot) p.onAccent else p.text,
                        fontSize = 9.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody,
                    )
                    Text(
                        "${i + 1}",
                        color = if (isRoot) p.onAccent.copy(alpha = 0.8f) else p.muted,
                        fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = ScBody,
                    )
                }
            }
        }
        // top tier — raised dark frosted-glass accidental keys
        groups.forEach { (_, offs, x) ->
            val spread = 11.dp
            offs.forEachIndexed { j, off ->
                val pc = (rootPc + off).mod(12)
                val hot = pc in chordPcs
                val shift = spread * (j - (offs.size - 1) / 2f)
                Box(
                    Modifier.offset(x = x + shift, y = 4.dp)
                        .size(width = 28.dp, height = 32.dp)
                        .shadow(3.dp, RoundedCornerShape(6.dp))
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (hot) Brush.verticalGradient(listOf(p.accent, p.accent.copy(alpha = 0.75f)))
                            else Brush.verticalGradient(listOf(p.pianoBlackTop, p.pianoBlackBottom))
                        )
                        .border(
                            if (hot) 1.5.dp else 0.5.dp,
                            if (hot) p.accent else p.border,
                            RoundedCornerShape(6.dp),
                        )
                        .clickable { onPlay(60 + rootPc + off) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        TheoryEngine.noteName(pc, flats),
                        color = if (hot) p.onAccent else p.muted,
                        fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody,
                    )
                }
            }
        }
    }
}

/** String deck: tuning column + metallic-wire fretboard with note badges
 *  (solid gold root, translucent-gold chord tones, frosted scale tones). */
@Composable
private fun GlassFretDeck(
    p: TheoryPalette,
    instrument: TheoryEngine.Instrument,
    span: IntRange,
    rootPc: Int,
    flats: Boolean,
    scalePcs: Set<Int>,
    chordPcs: Set<Int>,
    mode: TheoryEngine.ScaleMode,
    onPlay: (Int) -> Unit,
) {
    val strings = instrument.opens
    val play by rememberUpdatedState(onPlay)
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(span, instrument, rootPc) {
        detectTapGestures { point ->
            val colW = (size.width - 26.dp.toPx()) / span.count()
            val rowH = size.height / strings.size
            val col = ((point.x - 26.dp.toPx()) / colW).toInt()
            val row = (point.y / rowH).toInt()
            if (col in 0 until span.count() && row in strings.indices) {
                play(strings[row] + span.first + col)
            }
        }
    }) {
        val labelW = 26.dp
        val colW = (maxWidth - labelW) / span.count()
        val rowH = maxHeight / strings.size
        val thin = if (instrument == TheoryEngine.BASS) 1.4f else 1.1f
        val thick = if (instrument == TheoryEngine.BASS) 2.75f else if (instrument == TheoryEngine.UKE) 2.0f else 2.2f
        Canvas(Modifier.fillMaxSize()) {
            // fret wires
            for (c in 0..span.count()) {
                drawLine(
                    p.fretWire, Offset(labelW.toPx() + c * colW.toPx(), 4.dp.toPx()),
                    Offset(labelW.toPx() + c * colW.toPx(), size.height - 4.dp.toPx()),
                    (if (c == 0) 2.2f else 1.2f).dp.toPx(),
                )
            }
            // strings (graduated metallic)
            strings.forEachIndexed { r, _ ->
                val w = thin + (thick - thin) * r / (strings.size - 1).coerceAtLeast(1).toFloat()
                drawLine(
                    p.fretWire.copy(alpha = 0.85f),
                    Offset(labelW.toPx(), rowH.toPx() * (r + 0.5f)),
                    Offset(size.width, rowH.toPx() * (r + 0.5f)),
                    w.dp.toPx(),
                )
            }
            // position dots at 3/5/7/9/12 inside the span
            listOf(3, 5, 7, 9, 12).forEach { f ->
                if (f in span) {
                    val c = f - span.first
                    val cx = labelW.toPx() + (c + 0.5f) * colW.toPx()
                    if (f == 12) {
                        drawCircle(Color.White.copy(alpha = 0.14f), 3.dp.toPx(), Offset(cx, rowH.toPx() * 2f))
                        drawCircle(Color.White.copy(alpha = 0.14f), 3.dp.toPx(), Offset(cx, rowH.toPx() * 4f))
                    } else {
                        drawCircle(Color.White.copy(alpha = 0.14f), 3.dp.toPx(), Offset(cx, rowH.toPx() * strings.size / 2f))
                    }
                }
            }
        }
        // open-string labels (tap = play open)
        strings.forEachIndexed { r, open ->
            Box(
                Modifier.offset(x = 0.dp, y = rowH * r).size(width = labelW, height = rowH)
                    .clickable { onPlay(open) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    TheoryEngine.noteName(open % 12, flats),
                    color = p.muted, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody,
                )
            }
        }
        // note markers
        strings.forEachIndexed { r, open ->
            span.forEach { fret ->
                val pc = (open + fret) % 12
                if (pc !in scalePcs) return@forEach
                val isRoot = pc == rootPc
                val isChordTone = pc in chordPcs
                val cx = labelW + colW * (fret - span.first + 0.5f)
                val cy = rowH * (r + 0.5f)
                val d = minOf(rowH, colW) * 0.62f
                Box(
                    Modifier.offset(x = cx - d / 2, y = cy - d / 2).size(d)
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                isRoot -> p.accent
                                isChordTone -> p.accentGlow
                                else -> p.card
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                isRoot -> p.accent
                                isChordTone -> p.accent
                                else -> p.border
                            },
                            RoundedCornerShape(50),
                        )
                        .clickable { onPlay(open + fret) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        TheoryEngine.noteName(pc, flats),
                        color = if (isRoot) p.onAccent else if (isChordTone) p.accent else p.muted,
                        fontSize = 6.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = ScBody, maxLines = 1,
                    )
                }
            }
        }
    }
}
