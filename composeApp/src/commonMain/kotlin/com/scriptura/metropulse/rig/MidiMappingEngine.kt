/* MidiMappingEngine.kt — 1-key MIDI Learn + CC/PC dispatch (commonMain).
   Touch a control → move the hardware pedal → binding stored in the preset.
   Dispatch converts live CC/PC bytes from MidiControllerDriver into
   parameter writes and transport actions. */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class MidiMappingEngine(private val rig: LiveRigManager) {

    sealed class Target {
        data class Knob(val lane: Int, val slot: Int, val param: String) : Target()
        data class Action(val name: String) : Target()
    }

    /* CC# -> target */
    private val _bindings = MutableStateFlow<Map<Int, Target>>(emptyMap())
    val bindings: StateFlow<Map<Int, Target>> = _bindings

    /* learn state machine */
    private val _learnArmed = MutableStateFlow(false)
    val learnArmed: StateFlow<Boolean> = _learnArmed
    private var pendingTarget: Target? = null

    private val _lastLearned = MutableStateFlow<Pair<Int, Target>?>(null)
    val lastLearned: StateFlow<Pair<Int, Target>?> = _lastLearned

    fun removeBinding(key: Int) { _bindings.value = _bindings.value - key }

    fun toggleLearn() { _learnArmed.value = !_learnArmed.value; if (!_learnArmed.value) pendingTarget = null }
    fun cancelLearn() { _learnArmed.value = false; pendingTarget = null }

    /** Called by the UI when a control is touched while learn is armed. */
    fun armTarget(target: Target) {
        if (!_learnArmed.value) return
        pendingTarget = target
    }

    /** Feed every parsed MIDI message here (already decoded by the driver). */
    fun onMidi(status: Int, data1: Int, data2: Int) {
        val cmd = status and 0xF0
        when (cmd) {
            0xB0 -> onCC(data1, data2)
            0xC0 -> onProgramChange(data1)
            0x80 -> onNote(0, data1)
            0x90 -> onNote(1, data1)
            0xE0 -> { /* pitch bend -> global wah sweep if bound */ }
        }
    }

    private fun onCC(cc: Int, value: Int) {
        val t = pendingTarget
        if (_learnArmed.value && t != null) {
            _bindings.value = _bindings.value - cc + (cc to t)
            _lastLearned.value = cc to t
            _learnArmed.value = false
            pendingTarget = null
            return
        }
        when (val target = _bindings.value[cc]) {
            is Target.Knob -> {
                val slot = rig.preset.value.lanes[target.lane][target.slot] ?: return
                val def = RigCatalog.byId(slot.moduleId) ?: return
                val row = def.params.firstOrNull { it.key == target.param } ?: return
                val min = row.min; val max = row.max
                rig.setParam(target.lane, target.slot, target.param, min + (max - min) * (value / 127f))
            }
            is Target.Action -> when (target.name) {
                "tapTempo" -> rig.transportAction(LiveRigManager.Transport.PLAY)
                "looperRec" -> rig.transportAction(LiveRigManager.Transport.REC)
                "looperPlay" -> rig.transportAction(LiveRigManager.Transport.PLAY)
                "looperOverdub" -> rig.transportAction(LiveRigManager.Transport.OVERDUB)
                "looperStop" -> rig.transportAction(LiveRigManager.Transport.STOPPED)
            }
            null -> { /* unbound CC */ }
        }
    }

    private fun onNote(velocity: Int, note: Int) {
        if (velocity == 0) return
        when (val target = _bindings.value[128 + note]) {
            is Target.Action -> when (target.name) {
                "looperRec" -> rig.transportAction(LiveRigManager.Transport.REC)
                "looperPlay" -> rig.transportAction(LiveRigManager.Transport.PLAY)
                "looperOverdub" -> rig.transportAction(LiveRigManager.Transport.OVERDUB)
                "looperStop" -> rig.transportAction(LiveRigManager.Transport.STOPPED)
            }
            else -> {}
        }
    }

    /** PC 0–127 (+ optional bank MSB) → seamless preset switching. */
    var onProgramChange: ((Int) -> Unit)? = null
    private fun onProgramChange(pc: Int) { onProgramChange?.invoke(pc) }

    /* v1.39.3: also parse "note-<n>" keys — note bindings are stored under
       128+note and the old parser (cc.toIntOrNull) dropped them on restore. */
    fun restoreBindings(map: Map<String, MidiBinding>) {
        _bindings.value = map.entries.mapNotNull { (cc, b) ->
            val t = when (b.kind) {
                "knob" -> Target.Knob(b.lane, b.slot, b.param)
                "action" -> Target.Action(b.action)
                else -> return@mapNotNull null
            }
            val key = when {
                cc.startsWith("note-") -> (cc.removePrefix("note-").toIntOrNull() ?: return@mapNotNull null) + 128
                else -> cc.toIntOrNull() ?: return@mapNotNull null
            }
            key to t
        }.toMap()
    }
}
