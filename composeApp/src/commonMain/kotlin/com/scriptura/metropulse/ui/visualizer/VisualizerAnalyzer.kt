package com.scriptura.metropulse.ui.visualizer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/* The right-edge Analyzer drawer — the reference's Analyzer.kt verbatim:
 * finger notes anywhere on the neck (tap frets while the analyzer is open),
 * the shape is reverse-identified against every root × the 10 chord
 * qualities (exact pitch-class subset, an omitted 5th accepted on 4-note
 * chords), the best match's name goes big, every fingered note gets its
 * interval role, and weaker matches ("or …") list underneath. */

internal data class Match(val name: String, val root: Int, val omitted5: Boolean, val slash: Boolean)

internal fun findChords(midis: List<Int>): List<Match> {
    val bass = midis.minOrNull()?.mod(12) ?: return emptyList()
    val classes = midis.map { it.mod(12) }.toSet()
    return classes.flatMap { root ->
        val have = classes.map { (it - root).mod(12) }.toSet()
        CHORDS.getValue("Chords").mapNotNull { shape ->
            val want = shape.steps.toSet()
            val omitted = want.size > 3 && have == want - 7
            if (have != want && !omitted) return@mapNotNull null
            val suffix = when (shape.name) { "Major" -> ""; "Minor" -> "m"; else -> shape.name.lowercase() }
            val slash = if (root == bass) "" else "/" + NAMES[bass]
            Match(NAMES[root] + suffix + slash, root, omitted, root != bass)
        }
    }.sortedWith(compareBy<Match>({ it.omitted5 }, { it.slash }))
}

@Composable
internal fun AnalyzerPanel(picked: Map<Int, Int>, modifier: Modifier, onClear: () -> Unit, onDone: () -> Unit) {
    val midis = picked.map { (string, fret) -> OPEN[string] + fret }.sorted()
    val matches = findChords(midis)
    val best = matches.firstOrNull()
    Column(
        modifier.fillMaxHeight().background(Color(0xFF0C0C0F)).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label("Analyzer", Cyan, 16)
        Label("Done", Cyan, 14, Modifier.clickable(onClick = onDone))
        Label(best?.name ?: "Tap notes", Color.White, 28)
        if (best?.omitted5 == true) Label("omitted 5th", Dim, 12)
        midis.forEach { midi ->
            val role = best?.let { "  " + DEGREES[(midi - it.root).mod(12)] } ?: ""
            Label(NAMES[midi % 12] + role, Color.White, 14)
        }
        matches.drop(1).forEach { Label("or ${it.name}", Dim, 13) }
        Chip("Clear", false) { onClear() }
    }
}
