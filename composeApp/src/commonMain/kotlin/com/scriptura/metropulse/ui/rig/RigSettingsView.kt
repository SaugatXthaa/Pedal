/* RigSettingsView.kt — QC device settings as a full screen, same-to-same:
   section rail (INPUTS / OUTPUT / MIDI LINK / ABOUT) + rows. The MIDI LINK
   rows bind directly to MidiLinkSettings — the channel gate / clock in-out /
   thru / ignore-duplicate-PC flags consumed by MidiMessageFilter inside the
   MIDI driver on both Android (android.media.midi) and iOS (CoreMIDI). */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.MidiLinkSettings
import com.scriptura.metropulse.rig.MidiLinkState
import com.scriptura.metropulse.rig.LiveRigManager

private val QcCard = Color(0xFF1B1C22)
private val QcRow = Color(0xFF202128)
private val QcLine = Color(0x14FFFFFF)
private val QcAccent = Color(0xFFFF6A00)
private val QcInk = Color(0xFFE7EAEE)
private val QcDim = Color(0xFF79839A)

private val SECTIONS = listOf("INPUTS", "OUTPUT", "MIDI LINK", "ABOUT")

@Composable
fun RigSettingsView(rig: LiveRigManager, modifier: Modifier = Modifier) {
    var section by remember { mutableStateOf("MIDI LINK") }
    val link by MidiLinkSettings.state.collectAsState()
    val preset by rig.preset.collectAsState()

    Row(modifier = modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
        /* section rail */
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .width(168.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(QcCard)
                .border(1.dp, QcLine, RoundedCornerShape(14.dp))
                .padding(8.dp)
        ) {
            SECTIONS.forEach { s ->
                val active = section == s
                Text(
                    s,
                    fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp,
                    color = if (active) Color(0xFFFFB27A) else QcDim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Color(0x21FF6A00) else Color.Transparent)
                        .clickable { section = s }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))

        /* rows panel */
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            when (section) {
                "MIDI LINK" -> {
                    SettingsRow("MIDI CHANNEL", "deviceSettingsMidiSettingsView · midiChannel (OMNI = all 16)") {
                        ChipRow(
                            options = listOf("OMNI") + (1..16).map { it.toString() },
                            current = if (link.channel == 0) "OMNI" else link.channel.toString(),
                            onPick = { pick -> MidiLinkSettings.setChannel(if (pick == "OMNI") 0 else pick.toInt()) }
                        )
                    }
                    SettingsRow("CLOCK IN", "external 24 PPQN → BPM sync (0xFA/0xF8/0xFC)") {
                        ToggleRow(MidiLinkState::clockIn, link, "CLOCK IN")
                    }
                    SettingsRow("CLOCK OUT", "24 PPQN pump while the transport rolls") {
                        ToggleRow(MidiLinkState::clockOut, link, "CLOCK OUT")
                    }
                    SettingsRow("MIDI THRU", "echo admitted bytes to the device outputs") {
                        ToggleRow(MidiLinkState::midiThru, link, "MIDI THRU")
                    }
                    SettingsRow("IGNORE DUPLICATE PC", "swallow repeated program changes inside 300 ms") {
                        ToggleRow(MidiLinkState::ignoreDupPc, link, "IGNORE DUP PC")
                    }
                    SettingsRow("LEARNED BINDINGS", "1-key MIDI Learn → knob / transport targets") {
                        Text("ARM LEARN ON ANY KNOB — MOVE A FADER TO BIND", fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold, color = QcDim, modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
                "INPUTS" -> {
                    SettingsRow("INPUT SOURCE", "Hi-Z instrument path · aux / line") {
                        Text("IN 1 USB · IN 2 BUS — routed on the STAGE matrix", fontSize = 9.sp, color = QcDim,
                            modifier = Modifier.padding(vertical = 8.dp))
                    }
                    SettingsRow("MASTER VOLUME", "drives rig.setMasterVolume") {
                        StepperRow("${(preset.masterVolume * 100).toInt()}%",
                            onDown = { rig.setMasterVolume((preset.masterVolume - 0.05f).coerceIn(0f, 1.5f)) },
                            onUp = { rig.setMasterVolume((preset.masterVolume + 0.05f).coerceIn(0f, 1.5f)) })
                    }
                }
                "OUTPUT" -> {
                    SettingsRow("STEREO WIDTH", "${preset.stereoWidth.toInt()}% · M/S matrix") {
                        StepperRow("${preset.stereoWidth.toInt()}%",
                            onDown = { rig.setStereoWidth((preset.stereoWidth - 10f).coerceIn(0f, 180f)) },
                            onUp = { rig.setStereoWidth((preset.stereoWidth + 10f).coerceIn(0f, 180f)) })
                    }
                    SettingsRow("ROOM AIR", "${preset.roomAir.toInt()}% · 0.45 ms HAAS · brickwall limiter") {
                        StepperRow("${preset.roomAir.toInt()}%",
                            onDown = { rig.setRoomAir((preset.roomAir - 5f).coerceIn(0f, 100f)) },
                            onUp = { rig.setRoomAir((preset.roomAir + 5f).coerceIn(0f, 100f)) })
                    }
                    SettingsRow("TEMPO", "${preset.bpm} BPM · drum machine + delay sync") {
                        StepperRow("${preset.bpm} BPM",
                            onDown = { rig.setBpm(preset.bpm - 2) },
                            onUp = { rig.setBpm(preset.bpm + 2) })
                    }
                }
                "ABOUT" -> {
                    SettingsRow("SCRIPTURA STAGE", "offline rig workstation · KMP + C++17 native DSP") {
                        Text("v19", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0E1116),
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xFFE03030))
                                .padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                    InfoNote("ENGINE · native-dsp (JNI / cinterop) C ABI with the PHASE Ø polarity slot · " +
                        "CATALOG · mirrored from the Quad Cortex study (QC Control 4.2.0 schema) · " +
                        "MIDI LINK · channel gate + CLOCK IN/OUT 24 PPQN + THRU + IGNORE DUPLICATE PC wired " +
                        "into MidiMessageFilter inside the MIDI driver (Android android.media.midi / iOS CoreMIDI) · " +
                        "UI/UX same-to-same with the extracted QC design language.")
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(label: String, sub: String, content: @Composable RowScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(QcRow)
            .border(1.dp, QcLine, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = QcInk)
        Text(sub, fontSize = 8.sp, color = QcDim, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun ChipRow(options: List<String>, current: String, onPick: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())) {
        options.forEach { o ->
            val active = o == current
            Text(
                o,
                fontSize = 9.sp, fontWeight = FontWeight.Bold,
                color = if (active) Color(0xFF140900) else QcDim,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) QcAccent else Color(0x0DFFFFFF))
                    .clickable { onPick(o) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ToggleRow(selector: (MidiLinkState) -> Boolean, link: MidiLinkState, label: String) {
    val on = selector(link)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) Color(0x21FF6A00) else Color(0x0DFFFFFF))
            .border(1.dp, if (on) QcAccent.copy(alpha = 0.7f) else QcLine, RoundedCornerShape(999.dp))
            .clickable {
                when (label) {
                    "CLOCK IN" -> MidiLinkSettings.setClockIn(!on)
                    "CLOCK OUT" -> MidiLinkSettings.setClockOut(!on)
                    "MIDI THRU" -> MidiLinkSettings.setThru(!on)
                    "IGNORE DUP PC" -> MidiLinkSettings.setIgnoreDupPc(!on)
                }
            }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Box(
            Modifier.size(9.dp).clip(RoundedCornerShape(999.dp))
                .background(if (on) QcAccent else Color(0xFF565D6C))
        )
        Spacer(Modifier.width(7.dp))
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
            color = if (on) Color(0xFFFFB27A) else QcDim)
    }
}

@Composable
private fun StepperRow(value: String, onDown: () -> Unit, onUp: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("−", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = QcInk,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x0DFFFFFF))
                .clickable { onDown() }.padding(horizontal = 12.dp, vertical = 4.dp))
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = QcInk)
        Text("+", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = QcInk,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x0DFFFFFF))
                .clickable { onUp() }.padding(horizontal = 12.dp, vertical = 4.dp))
    }
}

@Composable
private fun InfoNote(text: String) {
    Text(text, fontSize = 8.5.sp, lineHeight = 13.sp, color = QcDim,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
}
