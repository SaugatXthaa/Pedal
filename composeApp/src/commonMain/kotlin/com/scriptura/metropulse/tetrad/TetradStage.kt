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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.rig.*
import kotlinx.coroutines.delay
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
     * bound in TetradModel.init (usbBindEngine). */
    LaunchedEffect(Unit) {
        runCatching { stack.engineBridge.create(48000.0, 256) }
        runCatching { stack.rig.loadPreset(stack.rig.preset.value) }
        runCatching { stack.engineBridge.startAudio(48000, 128) }
        stack.usb.applyProfile(model.preset.instrument)
    }
    LaunchedEffect(Unit) {
        while (true) {
            model.pollMeters()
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
        val k = minOf(stageWpx / T_WIDTH, stageHpx / T_HEIGHT)
        val offX = (stageWpx - T_WIDTH * k) / 2f
        val offY = (stageHpx - T_HEIGHT * k) / 2f

        /* immediate-mode layout rebuild (reads snapshot state → recompose) */
        val layout = buildTetradLayout(model)
        var pressedItem by remember { mutableStateOf<TItem?>(null) }

        fun virtual(x: Float, y: Float) = Offset((x - offX) / k, (y - offY) / k)
        fun virtualDelta(x: Float, y: Float) = Offset(x / k, y / k)

        val gesture = Modifier.pointerInput(layout) {
            val dragSlop = 10f
            val longPressMs = 750L
            awaitEachGesture {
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
                            if (abs(totalDx) > dragSlop || abs(totalDy) > dragSlop) moved = true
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
                        0 -> if (abs(totalDx) > dragSlop || abs(totalDy) > dragSlop) {
                            dragging = true
                            mode = if (layout.scrollerAt(v0.x, v0.y) != null && hit?.onTap == null) 2 else 4
                        }
                        1 -> {
                            if (abs(totalDx) > dragSlop || abs(totalDy) > dragSlop) dragging = true
                            val vd = virtualDelta(delta.x, delta.y)
                            hit?.onDrag?.invoke(vd.x, vd.y)
                            change.consume()
                        }
                        2 -> {
                            val vd = virtualDelta(0f, delta.y)
                            layout.scrollerAt(v0.x, v0.y)?.onScroll?.invoke(vd.y)
                            change.consume()
                        }
                        3 -> {
                            if (abs(totalDx) > dragSlop || abs(totalDy) > dragSlop) {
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
                        val vEnd = virtual(down.position.x + totalDx, down.position.y + totalDy)
                        val target = layout.hit(vEnd.x, vEnd.y)?.tag as? SlotRef
                        if (target != null && (target.lane != ref.lane || target.col != ref.col)) {
                            model.moveBlock(ref.lane, ref.col, target.lane, target.col)
                        }
                    }
                } else if (!longPressFired && !dragging) {
                    hit?.onTap?.invoke()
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

/* full builder: screen + overlays in draw order */
fun buildTetradLayout(m: TetradModel): TetradLayout {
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
    // modal overlays
    if (m.saveTargetOpen) buildSaveTarget(m, l)
    if (m.sceneDraft) buildSceneDraft(m, l)
    if (m.keyboard != null) buildKeyboard(m, l)
    if (m.numeric != null) buildNumeric(m, l)
    if (m.dialog != null) buildDialog(m, l)
    if (m.mainMenu) buildMainMenu(m, l)
    // toast pill (screens/mod.rs): width = text + 48, centred at y 424
    val toastText = m.toastActive(nowMs())
    if (toastText != null) {
        val w = (estimateTextWidth(toastText, 16) + 48f).toInt().coerceAtMost(760)
        l.push(TRect((T_WIDTH - w) / 2, 424, w, 36), toastText, Look.Toast)
    }
    return l
}
