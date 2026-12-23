package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.AudioBible
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.bible.translation

/* ── Global Audio Bible mini player ───────────────────────────────────────
 * Floating glass bar above the tab bar (reference IMG_6355): the audio
 * book is playable and CONTROLS live here everywhere — Home, Songs, Notes,
 * Settings — while it keeps playing across tab changes. NOT shown on the
 * Guitar tab (its mic does the tuning; App.kt pauses playback there).
 * The progress line is fully SLIDEABLE/SEEKABLE (drag or tap) — recorded
 * chapters seek in time, device-voice chapters jump segment.
 * User request (IMG_6367): the bar is MORE VISIBLE — near-opaque card
 * fill, brighter inks, bigger title — and the progress line is THICKER
 * (7dp) with a grabbable thumb so seeking is easy. */

@Composable
fun AudioBibleMiniBar(
    onOpenChapter: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = scColors().isDark
    // while the thumb is being dragged the bar follows the finger, not the
    // playback state; null = not dragging
    var dragFrac by remember { mutableStateOf<Float?>(null) }

    Box(
        modifier
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = Color.Black,
                spotColor = Color.Black,
            )
            .clip(RoundedCornerShape(18.dp))
            .background(scColors().card.copy(alpha = 0.97f))
            .border(1.dp, glassRimBrush(dark), RoundedCornerShape(18.dp)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // title block — tapping opens the chapter that is playing
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenChapter(AudioBible.bookId, AudioBible.chapter) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(scColors().primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        ScSpeakerIcon(Modifier.size(19.dp), scColors().accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            ne("Audio Bible — ", "अडियो बाइबल — ") + "${AudioBible.bookName} ${AudioBible.chapter}",
                            fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                            color = scColors().foreground, maxLines = 1,
                        )
                        Text(
                            when {
                                AudioBible.downloading ->
                                    "${translation(AudioBible.transId).name} · " + ne("Loading… ", "लोड हुँदै… ") + "${(AudioBible.downloadProgress * 100).toInt()}%"
                                AudioBible.voice ->
                                    "${translation(AudioBible.transId).name} · " + ne("Offline voice", "अफलाइन आवाज")
                                else ->
                                    "${translation(AudioBible.transId).name} · " + ne("Recorded audio", "रेकर्डेड अडियो")
                            },
                            fontSize = 10.5.sp, color = scColors().mutedFg, maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                // speed cycle pill (0.75x … 2x)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(scColors().muted.copy(alpha = 0.85f))
                        .clickable { AudioBible.cycleSpeed() }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                ) {
                    Text(
                        speedLabel(AudioBible.speed),
                        fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = scColors().foreground,
                    )
                }
                Spacer(Modifier.width(7.dp))
                // play / pause
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(scColors().primary)
                        .clickable { if (AudioBible.playing) AudioBible.pause() else AudioBible.resume() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (AudioBible.playing) {
                        ScPauseIcon(Modifier.size(16.dp), scColors().primaryFg)
                    } else {
                        ScPlayIcon(Modifier.size(16.dp), scColors().primaryFg)
                    }
                }
                Spacer(Modifier.width(7.dp))
                // close / unload
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { AudioBible.stop() },
                    contentAlignment = Alignment.Center,
                ) {
                    ScCloseIcon(Modifier.size(15.dp), scColors().mutedFg)
                }
            }

            Spacer(Modifier.height(8.dp))

            // slideable / seekable progress line — tap or drag anywhere.
            // ROOT CAUSE FIXED (v1.28.0, "still same issue for the progress
            // bar"): the played line used align(Alignment.Center) — Compose's
            // Center centers BOTH axes, so a partial-width gold fill floated
            // in the MIDDLE of the track, detached from the thumb (exactly
            // the floating segment in the user's screenshot). A fill must
            // anchor CenterStart so it grows from the left edge to the thumb.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        AudioBible.downloading -> "${(AudioBible.downloadProgress * 100).toInt()}%"
                        AudioBible.voice -> "${AudioBible.voiceSeg + 1}/${AudioBible.segCount.coerceAtLeast(1)}"
                        // while the thumb is dragged, the clock follows the
                        // finger instead of the playback position
                        dragFrac != null && AudioBible.dur > 0 -> fmtTime(AudioBible.dur * dragFrac!!)
                        else -> fmtTime(AudioBible.pos)
                    },
                    fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground,
                    textAlign = TextAlign.End, modifier = Modifier.width(44.dp),
                )
                Spacer(Modifier.width(8.dp))

                val stateFrac = when {
                    // DOWNLOADING — the bar visualizes the chapter download
                    // itself (user: "download option not showing / not
                    // visible properly"): the accent line fills with the
                    // real HTTP progress instead of sitting at zero
                    AudioBible.downloading -> AudioBible.downloadProgress.coerceIn(0f, 1f)
                    AudioBible.voice ->
                        if (AudioBible.segCount > 0) (AudioBible.voiceSeg + 1f) / AudioBible.segCount else 0f
                    AudioBible.dur > 0 -> AudioBible.pos / AudioBible.dur
                    else -> 0f
                }
                val frac = (dragFrac ?: stateFrac).coerceIn(0f, 1f)

                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        // seeking is meaningless until the chapter file exists —
                        // the detectors are keyed on `downloading` so they
                        // come alive the moment playback can begin
                        .pointerInput(AudioBible.downloading) {
                            if (AudioBible.downloading) return@pointerInput
                            detectTapGestures { offset ->
                                AudioBible.seekToFraction(
                                    (offset.x / size.width.toDouble()).toFloat(),
                                )
                            }
                        }
                        .pointerInput(AudioBible.downloading) {
                            if (AudioBible.downloading) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    dragFrac = (offset.x / size.width.toDouble())
                                        .toFloat().coerceIn(0f, 1f)
                                },
                                onHorizontalDrag = { change, _ ->
                                    dragFrac = (change.position.x / size.width.toDouble())
                                        .toFloat().coerceIn(0f, 1f)
                                    change.consume()
                                },
                                onDragEnd = {
                                    dragFrac?.let { AudioBible.seekToFraction(it) }
                                    dragFrac = null
                                },
                                onDragCancel = { dragFrac = null },
                            )
                        },
                ) {
                    val trackW = maxWidth
                    // track — clearly visible against the card fill
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .align(Alignment.CenterStart)
                            .clip(RoundedCornerShape(50))
                            .background(scColors().mutedFg.copy(alpha = 0.35f)),
                    )
                    // played line — accent, thicker than before (user request).
                    // CenterStart: grows from the LEFT edge up to the thumb
                    // (the old align(Alignment.Center) floated it mid-track).
                    Box(
                        Modifier
                            .fillMaxWidth(frac)
                            .height(9.dp)
                            .align(Alignment.CenterStart)
                            .clip(RoundedCornerShape(50))
                            .background(scColors().accent),
                    )
                    // grabbable thumb — makes the seek affordance obvious
                    Box(
                        Modifier
                            .size(18.dp)
                            .align(Alignment.CenterStart)
                            .offset(x = trackW * frac - 9.dp)
                            .clip(CircleShape)
                            .background(scColors().accent)
                            .border(2.dp, scColors().card, CircleShape),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (AudioBible.voice) "voice" else fmtTime(if (AudioBible.dur > 0) AudioBible.dur else 0f),
                    fontSize = 10.5.sp, color = scColors().mutedFg,
                    modifier = Modifier.width(44.dp),
                )
            }
        }
    }
}

/* "1.0" → "1x", "0.75" → "0.75x" */
private fun speedLabel(rate: Float): String {
    val s = rate.toString()
    return if (s.endsWith(".0")) s.dropLast(2) + "x" else s + "x"
}

/* "1:23" / "12:05" — shared by the mini bar */
internal fun fmtTime(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}
