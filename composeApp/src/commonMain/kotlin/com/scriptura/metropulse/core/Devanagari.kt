package com.scriptura.metropulse.core

/* Devanagari → Latin transliteration (offline, pure Kotlin).
 *
 * WHY THIS EXISTS: the Audio Bible speaks the bundled chapter text with the
 * device's TTS voice. Devices WITHOUT a Devanagari-capable voice (Nepali /
 * Hindi / Marathi / Sanskrit …) cannot read Nepali scripture — the engine
 * either recites punctuation names, races through the verse in a garbled
 * rush, or fails the utterance instantly so the chapter "plays" twice as
 * fast with most text skipped (user: "NNRV audio bible is 2x faster in the
 * normal 1x speed"). When the platform-side voice chain finds no Devanagari
 * voice, the reader feeds the engine this Romanized text instead — EVERY
 * voice reads Latin letters at its natural rate, so playback is always at
 * true 1x and every word is spoken.
 *
 * The scheme is deliberately TTS-friendly (English-voice readable) rather
 * than scholarly IAST: long ā is written "a" ("राम" → "ram"), ि/ी → "i",
 * ु/ू → "u", so the English voice produces natural word shapes ("utpatti",
 * "yehovako darshan"). Consonant clusters carry the inherent "a" only when
 * no vowel sign or virama follows ("उत्पत्ति" → "utpatti"). */

/* consonants map to their PURE sound; the inherent "a" is appended by the
 * cluster scanner depending on what follows (vowel sign / virama / nothing) */
private val CONS: Map<Char, String> = mapOf(
    'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
    'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
    'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
    'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
    'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
    'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
    'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
    'ळ' to "l",
    // nukta variants (क़ ख़ ग़ ज़ ड़ ढ़ फ़ य़) transliterate to their base sound
    '\u0958' to "k", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z", '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f",
)

private val VOWEL: Map<Char, String> = mapOf(
    'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i",
    'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri", 'ऌ' to "li",
    'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
    'ऎ' to "e", 'ऑ' to "o",
)

private val MATRA: Map<Char, String> = mapOf(
    'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
    'ृ' to "ri", 'ॄ' to "ri", 'ॢ' to "li", 'े' to "e", 'ै' to "ai",
    'ो' to "o", 'ौ' to "au", 'ॅ' to "e", 'ॉ' to "o",
)

private const val NUKTA = '़'      // U+093C combining nukta
private const val VIRAMA = '्'     // U+094D virama (halant) — suppresses inherent "a"
private const val ANUSVARA = 'ं'   // U+0902 → n
private const val CANDRABINDU = 'ँ' // U+0901 → n
private const val VISARGA = 'ः'    // U+0903 → h

fun devanagariToLatin(text: String): String {
    if (!text.any { it in '\u0900'..'\u097F' }) return text
    val out = StringBuilder(text.length + 16)
    var i = 0
    val n = text.length
    while (i < n) {
        val ch = text[i]
        when {
            ch == '\u200C' || ch == '\u200D' -> { i++ } // ZWNJ / ZWJ — invisible
            CONS.containsKey(ch) -> {
                out.append(CONS[ch])
                var j = i + 1
                if (j < n && text[j] == NUKTA) j++
                if (j < n && text[j] == VIRAMA) {
                    i = j + 1 // no inherent vowel; next consonant emits its own cluster
                } else if (j < n && MATRA.containsKey(text[j])) {
                    out.append(MATRA[text[j]])
                    i = j + 1
                } else {
                    out.append("a")
                    i = j
                }
            }
            VOWEL.containsKey(ch) -> { out.append(VOWEL[ch]); i++ }
            MATRA.containsKey(ch) -> { out.append(MATRA[ch]); i++ } // stray sign after vowel
            ch == ANUSVARA || ch == CANDRABINDU -> { out.append("n"); i++ }
            ch == VISARGA -> { out.append("h"); i++ }
            ch == NUKTA || ch == VIRAMA -> { i++ } // stray combinators — drop
            ch in '\u0966'..'\u096F' -> { out.append(('0' + (ch - '\u0966'))); i++ }
            ch == '॥' || ch == '।' || ch == '\u0964' || ch == '\u0965' -> { out.append(" "); i++ }
            else -> { out.append(ch); i++ } // Latin letters, digits, spaces pass through
        }
    }
    return out.toString()
}
