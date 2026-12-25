/* TetradStage.kt — the Compose host of the Tetrad touch UI: a fixed 800×480
   virtual stage scaled into the (landscape) window, immediate-mode layout
   rebuild on state change, Canvas rendering and a unified touch dispatcher
   (taps, long-press, knob drags, block drags, scrolling). Also owns the
   audio/USB/MIDI lifecycle for plug-and-play. */
package com.scriptura.metropulse.tetrad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.rig.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

class TetradRigStack(
    val engineBridge: RigEngineBridge,
    val rig: LiveRigManager,
    val repository: PresetRepository,
    val midiEngine: MidiMappingEngine,
    val usb: UsbAudioDriver,
    val midiDriver: MidiControllerDriver,
)

/** Stage-to-screen transform captured per gesture (see pointerInput below). */
private class StageTx(val k: Float, val offX: Float, val offY: Float)

@Composable
fun rememberTetradRigStack(): TetradRigStack = remember {
    val engineBridge = RigEngineBridge()
    val rig = LiveRigManager(engineBridge)
    TetradRigStack(
        engineBridge = engineBridge,
        rig = rig,
        repository = PresetRepository(rig),
        midiEngine = MidiMappingEngine(rig),
        usb = UsbAudioDriver(),
        midiDriver = MidiControllerDriver(),
    )
}

@Composable
fun rememberTetradModel(stack: TetradRigStack, metronomeProvider: () -> MetronomeEngine?): TetradModel =
    remember { TetradModel(stack.rig, stack.engineBridge, stack.repository,
        stack.midiEngine, stack.usb, stack.midiDriver, metronomeProvider) }

@Composable
fun TetradStage(
    model: TetradModel,
    stack: TetradRigStack,
    modifier: Modifier = Modifier,
) {
    rememberTetradFontFamily()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val densityPx = density.density
    val fontScaleF = density.fontScale
    val spPerPx = remember(densityPx, fontScaleF) { 1f / (densityPx * fontScaleF) }
    val texter = remember(textMeasurer, spPerPx) { TetradTexter(textMeasurer, spPerPx) }

    /* engine lifecycle: BUILD the native engine first — startAudio (and every
     * assign/set call) is a no-op until rig_create() has produced a handle.
     * The old stage started audio on a null handle, so the pedals existed on
     * screen but the engine never ran — the "pedals are missing" report.
     * The stock chain was assigned while no engine existed either, so it is
     * replayed into the fresh engine, then the duplex path opens. USB
     * hot-plug is watched by the ticker (TetradModel.pollUsb) + the driver
     * bound in TetradModel.init (usbBindEngine).
     *
     * The bring-up runs OFF the UI thread (v1.38.3 lag/freeze fix):
     * startAudio opens the platform audio route — AVAudioSession setActive on
     * iOS, the oboe stream open on Android — and with a Bluetooth headset
     * attached that call blocks for hundreds of ms while iOS searches
     * routes. On the main thread it froze the whole stage the moment the
     * pedals opened ("too laggy, freezing, pressing anything does nothing").
     * Meter polling skips ticks until the flag flips, so no engine call ever
     * races the bring-up. */
    var engineUp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            runCatching { stack.engineBridge.create(48000.0, 256) }
            runCatching { stack.rig.loadPreset(stack.rig.preset.value) }
            runCatching { stack.engineBridge.startAudio(48000, 128) }
        }
        engineUp = true
        /* v1.39.3: re-arm USB hot-plug — model.shutdown() unregisters the
         * device callback when the stage is disposed (tab switch), and the
         * driver's start() is idempotent now, so leaving/re-entering the
         * pedals restores plug-and-play instead of dead device watching. */
        runCatching { stack.usb.start() }
        stack.usb.applyProfile(model.preset.instrument)
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (engineUp) model.pollMeters()
            delay(50)
        }
    }
    DisposableEffect(Unit) {
        onDispose { model.shutdown() }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black)) {
        val d = density.density
        val stageWpx = maxWidth.value * d
        val stageHpx = maxHeight.value * d
        /* FULL-BLEED stage (user: "remove these black spaces … open full mode
         * without any gaps"): keep the 800×480 design grid and scale with
         * min(winW/800, winH/480) — the FIT scale — but instead of centering
         * a letterboxed stage, GROW the virtual canvas to the exact window
         * aspect. The spare space is real stage area painted by the screen
         * builders (canvas background), never black bars. */
        val k = minOf(stageWpx / 800f, stageHpx / 480f)
        setStageDims(
            (stageWpx / k).toInt().coerceAtLeast(800),
            (stageHpx / k).toInt().coerceAtLeast(480),
        )
        val offX = 0f
        val offY = 0f

        /* immediate-mode layout rebuild (reads snapshot state → recompose) */
        val layout = buildTetradLayout(model)
        var pressedItem by remember { mutableStateOf<TItem?>(null) }

        /* The gesture handler MUST survive recomposition (v1.38.3 touch fix):
         * screens with live meters (Tuner, Looper transport, I/O bars, Tempo
         * beat dots) rebuild this layout ~20×/s, and the old
         * pointerInput(layout) key cancelled and restarted the gesture
         * coroutine on EVERY rebuild — every tap was killed ~50 ms in, before
         * the finger lifted, so "pressing anything does nothing" on exactly
         * the screens that show live data. The handler now runs ONCE and
         * reads the CURRENT layout + stage transform via rememberUpdatedState. */
        val tx = remember(k, offX, offY) { StageTx(k, offX, offY) }
        val currentLayout by rememberUpdatedState(layout)
        val currentTx by rememberUpdatedState(tx)

        val gesture = Modifier.pointerInput(Unit) {
            /* touch slop in PHYSICAL px, straight from the platform:
             * the old hardcoded 10 px sat BELOW the platform touch slop
             * (≈21 px on a 480-dpi phone), so normal fingertip wobble
             * crossed it instantly — every tap became a "drag" and the
             * release branch suppressed the tap. That is the mechanical
             * root of "cannot choose anything, no cabs, no amps, effects":
             * NOTHING fired unless the finger lifted perfectly still. */
            val slopPx = viewConfiguration.touchSlop
            val longPressMs = 750L
            awaitEachGesture {
                val layout = currentLayout
                val t = currentTx
                fun virtual(x: Float, y: Float) = Offset((x - t.offX) / t.k, (y - t.offY) / t.k)
                fun virtualDelta(x: Float, y: Float) = Offset(x / t.k, y / t.k)
                val down = awaitFirstDown(requireUnconsumed = false)
                val v0 = virtual(down.position.x, down.position.y)
                val hit = layout.hit(v0.x, v0.y)
                pressedItem = hit
                var totalDx = 0f
                var totalDy = 0f
                var longPressFired = false
                var dragging = false
                var mode = 0   // 0 undecided, 1 knob, 2 scroll, 3 block, 4 plain-press
                if (hit?.dragLock == true && hit.onDrag != null) mode = 1
                else if (hit != null && hit.onTap == null && layout.scrollerAt(v0.x, v0.y) != null) mode = 2
                else if (hit?.tag is SlotRef) mode = 3

                /* phase 1 — long-press watch for pressable items */
                if (mode != 1 && hit?.onLongPress != null) {
                    val timedOut = withTimeoutOrNull(longPressMs) {
                        var moved = false
                        while (!moved) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            totalDx += delta.x; totalDy += delta.y
                            if (abs(totalDx) > slopPx || abs(totalDy) > slopPx) moved = true
                        }
                        moved
                    }
                    if (timedOut == null) {
                        longPressFired = true
                        dragging = true
                        hit.onLongPress?.invoke()
                        pressedItem = null
                    }
                }

                /* phase 2 — continue until release, dispatching drags */
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    val delta = change.positionChange()
                    totalDx += delta.x
                    totalDy += delta.y
                    when (mode) {
                        /* v1.39 scroll fix: the picker drawers (categories,
                         * model list) register a scroller over rows that all
                         * carry onTap — the old "hit.onTap == null" condition
                         * meant a drag starting on a row NEVER scrolled, so a
                         * 60-model list could not be scrolled at all. Now any
                         * vertical-dominant drag on a scrollable area scrolls
                         * (the tap is suppressed because dragging=true), while
                         * horizontal drags still land as plain presses. */
                        0 -> if (abs(totalDx) > slopPx || abs(totalDy) > slopPx) {
                            dragging = true
                            val scrollable = layout.scrollerAt(v0.x, v0.y) != null
                            mode = if (scrollable && abs(totalDy) >= abs(totalDx)) 2 else 4
                        }
                        1 -> {
                            if (abs(totalDx) > slopPx || abs(totalDy) > slopPx) dragging = true
                            val vd = virtualDelta(delta.x, delta.y)
                            hit?.onDrag?.invoke(vd.x, vd.y)
                            change.consume()
                        }
                        2 -> {
                            /* v1.39.2 — the raw delta made scrolling INVERTED:
                             * a natural drag-UP (delta.y < 0, "show me more
                             * models") DECREASED the offset and clamped at 0 —
                             * the list refused to move exactly when the user
                             * was browsing for their model. Negate so content
                             * follows the finger like every touch list. */
                            val vd = virtualDelta(0f, -delta.y)
                            // re-hit the scroller in the LATEST layout — the
                            // gesture-start snapshot's closures are the same
                            // but the viewport may have moved with content
                            currentLayout.scrollerAt(v0.x, v0.y)?.onScroll?.invoke(vd.y)
                            change.consume()
                        }
                        3 -> {
                            if (abs(totalDx) > slopPx || abs(totalDy) > slopPx) {
                                dragging = true
                                val ref = hit?.tag as? SlotRef
                                if (ref != null && model.slotAt(ref.lane, ref.col) != null) {
                                    val v = virtualDelta(totalDx, totalDy)
                                    model.blockDrag = (ref.lane to ref.col) to (v.x to v.y)
                                }
                            }
                            change.consume()
                        }
                        else -> change.consume()
                    }
                }
                pressedItem = null
                if (mode == 3 && dragging && !longPressFired) {
                    val ref = hit?.tag as? SlotRef
                    val drag = model.blockDrag
                    model.blockDrag = null
                    if (ref != null && drag != null) {
                        // hit-test the drop target in the LATEST layout — the
                        // chain may have re-laid while the block was in flight
                        val vEnd = virtual(down.position.x + totalDx, down.position.y + totalDy)
                        val target = currentLayout.hit(vEnd.x, vEnd.y)?.tag as? SlotRef
                        if (target != null && (target.lane != ref.lane || target.col != ref.col)) {
                            model.moveBlock(ref.lane, ref.col, target.lane, target.col)
                        }
                    }
                } else if (!longPressFired && !dragging) {
                    hit?.onTap?.invoke()
                } else if (!longPressFired && mode == 4 && hit?.onTap != null) {
                    /* touchscreen wobble: the press crossed the slop and became
                     * a plain press — but if the finger lifted back inside the
                     * pressed control, the user meant to TAP it (standard
                     * clickable semantics: fires when released inside). The
                     * old code cancelled unconditionally, so a tap with any
                     * drift over ~10 px never fired its handler. */
                    val end = virtual(down.position.x + totalDx, down.position.y + totalDy)
                    if (hit.bounds.grow(16, 16).contains(end.x, end.y)) {
                        hit.onTap?.invoke()
                    }
                }
            }
        }

        Canvas(Modifier.fillMaxSize().then(gesture)) {
            withTransform({
                translate(offX, offY)
                scale(k, k, pivot = Offset.Zero)
            }) {
                renderLayout(layout, model.palette, texter, pressedItem)
            }
        }
    }
}

/* Orientation host for the whole app (v1.39.3 bug-hunt fix).
 *
 * The old FullscreenLandscape covered ONE case only — landscape pedal
 * content arriving in a portrait window (the kt IPA). The INVERSE was
 * broken: on the kt IPA the window follows the physical sensor while the
 * pedals are up, and when the user left the stage (flag → portrait) with
 * the device still held sideways, the portrait app rendered sideways/
 * stretched in a landscape window with nothing able to rotate it back.
 *
 * This host always picks the right compensation for BOTH cases:
 *   landscape content + landscape window  → render directly
 *   landscape content + portrait window   → rotate 90° in (FullscreenLandscape)
 *   portrait  content + landscape window  → rotate -90° in (NEW)
 *   portrait  content + portrait window   → render directly
 * On Android the activity itself rotates, so the direct branches run —
 * this is a no-op there. */
@Composable
fun AdaptiveOrientation(landscape: Boolean, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth
        val mh = maxHeight
        when {
            landscape && mw >= mh -> content()
            landscape -> FullscreenLandscape(content)
            mw >= mh -> PortraitInLandscape(content)
            else -> content()
        }
    }
}

/** Portrait content rendered upright inside a landscape window: rotate the
 *  content -90° (counter-clockwise, matching the sensor's clockwise flip)
 *  and size it with swapped dimensions so it spans the window exactly.
 *  Compose maps pointer positions through the layer transform, so taps and
 *  the iOS edge-swipe back gesture keep working. */
@Composable
private fun PortraitInLandscape(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth
        val mh = maxHeight
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    // content sees PORTRAIT proportions (width = short edge,
                    // height = long edge) even though the window is landscape
                    .size(mh, mw)
                    .graphicsLayer {
                        rotationZ = -90f
                        transformOrigin = TransformOrigin(0f, 0f)
                        // a -90° rotation about (0,0) maps (x,y)→(y,-x):
                        // shift down by the box width to land in [0,h]×[0,w]
                        translationY = size.width
                    },
            ) {
                content()
            }
        }
    }
}

/* Fullscreen landscape host for the pedal stage (user: "Fix the landscape to
 * portrait for all section. Only keep landscape for pedals").
 *
 * On Android the activity flips to sensorLandscape while the Guitar tab is
 * up, so the window itself is landscape and the content renders directly.
 * On iOS there is NO Kotlin-bindable API to force a rotation (K/N 2.0.21
 * binds neither requestGeometryUpdate nor the KVC orientation hack) — the
 * kt IPA (framework-free, no Swift shell) can only ALLOW orientations. So
 * when the window arrives portrait, the stage is RENDERED rotated 90° and
 * sized with swapped dimensions: the pedals always appear as a full-bleed
 * landscape UI with zero gaps, regardless of what the OS decided. Compose
 * maps pointer positions through the layer transform, so taps/drags land
 * on the right virtual coordinates in both branches. */
@Composable
fun FullscreenLandscape(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mw = maxWidth
        val mh = maxHeight
        if (mw >= mh) {
            content()
        } else {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .size(mh, mw)
                        .graphicsLayer {
                            rotationZ = 90f
                            transformOrigin = TransformOrigin(0f, 0f)
                            // content height == window width: shift so the
                            // rotated box spans exactly [0, w] × [0, h]
                            translationX = size.height
                        },
                ) {
                    content()
                }
            }
        }
    }
}

/* full builder: screen + overlays in draw order */
fun buildTetradLayout(m: TetradModel): TetradLayout {
    /* v1.39.2 — observe the rig revision: the builders below read
     * rig.preset.value (unobserved StateFlow), so this read is what makes
     * knob drags / block picks / bypass toggles repaint the stage even on a
     * silent rig (no meter jitter to piggyback on). */
    @Suppress("UNUSED_VARIABLE")
    val rev = m.presetRev
    val l = TetradLayout()
    when (m.screen) {
        TScreen.GRID -> buildGrid(m, l)
        TScreen.GIG -> buildGig(m, l)
        TScreen.PRESETS -> buildPresets(m, l)
        TScreen.SETTINGS -> buildSettings(m, l)
        TScreen.IO -> buildIo(m, l)
        TScreen.TUNER -> buildTuner(m, l)
        TScreen.LOOPER -> buildLooper(m, l)
        TScreen.TEMPO -> buildTempo(m, l)
        TScreen.MAPPINGS -> buildMappings(m, l)
        TScreen.PICKER, TScreen.EXPRESSION -> buildGrid(m, l)
    }
    // editor panel docks below the chain on the Grid
    if (m.screen == TScreen.GRID && m.editorOpen) buildEditorPanel(m, l)
    // picker drawer over everything but overlays
    if (m.pickerTarget != null) buildPicker(m, l)
    // row menus (presets browser rows, block editor ⋮, looper ⋮) — one
    // dispatcher renders whichever ⋮ is armed (v1.39.1)
    if (m.rowMenu != null) buildRowMenu(m, l)
    // modal overlays
    if (m.saveTargetOpen) buildSaveTarget(m, l)
    if (m.sceneDraft) buildSceneDraft(m, l)
    if (m.keyboard != null) buildKeyboard(m, l)
    if (m.numeric != null) buildNumeric(m, l)
    if (m.dialog != null) buildDialog(m, l)
    if (m.mainMenu) buildMainMenu(m, l)
    // toast pill (screens/mod.rs): width = text + 48, anchored near the bottom
    val toastText = m.toastActive(nowMs())
    if (toastText != null) {
        val w = (estimateTextWidth(toastText, 16) + 48f).toInt().coerceAtMost((T_WIDTH - 40).coerceAtLeast(760))
        l.push(TRect((T_WIDTH - w) / 2, T_HEIGHT - 56, w, 36), toastText, Look.Toast)
    }
    return l
}
