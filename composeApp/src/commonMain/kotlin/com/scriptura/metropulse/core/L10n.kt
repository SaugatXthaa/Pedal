package com.scriptura.metropulse.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/* ── App language (English / नेपाली) ────────────────────────────────────
 * The Settings → App Language chips used to write the "app_lang" key and
 * NOTHING read it back — selecting नेपाली changed nothing (user: "Nepali
 * language translation is not working properly … make all the app's
 * language to Nepali").
 *
 * The effective language is resolved in App.kt:
 *   • an explicit override from Settings wins ("en" / "ne");
 *   • with no override, the UI FOLLOWS the selected Bible translation — a
 *     Nepali bible (NCB / NNRV / NPB) turns the whole app Nepali, an
 *     English bible turns it English, exactly as the user asked.
 *
 * Screens call [ne] with the English and Nepali copy; because [ScL10n.nepali]
 * is snapshot state, every reader recomposes the moment the language flips. */
object ScL10n {
    var nepali by mutableStateOf(false)
}

/** Picks the Nepali copy when the app language is Nepali, English otherwise. */
fun ne(en: String, nepali: String): String = if (ScL10n.nepali) nepali else en

/* ── Devanagari must never receive letter-spacing ────────────────────────
 * Tracking is a LATIN display technique (uppercase gold labels, "BPM",
 * "TIME SIGNATURE"). On Devanagari it tears words apart into spaced
 * aksharas — the user's report: "बिपिएम" rendered "बि पि ए म", the
 * time-signature title rendered "टा इम सि ग्ने चर" (gap in words).
 * Every tracked style that can receive Nepali copy passes its spacing
 * through this helper: any Devanagari character in the text collapses
 * the tracking to zero, Latin text keeps the design tracking. */
fun TextUnit.trackedFor(text: String): TextUnit =
    if (text.any { it.code in 0x900..0x97F }) 0.sp else this
