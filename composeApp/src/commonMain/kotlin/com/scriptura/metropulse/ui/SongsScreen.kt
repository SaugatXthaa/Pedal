package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.audioPreparePlayback
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.ScL10n
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.songs.LyricLine
import com.scriptura.metropulse.songs.SongEntry
import com.scriptura.metropulse.songs.SongsRepo
import com.scriptura.metropulse.songs.transposeChord
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/* Songs tab — port of the web songbook (iH): Bhajan/Chorus/Baal Chorus chips,
 * English + Tagalog songbooks via the menu sheet, Artists / All Songs /
 * Other Songs modes, search across numbers + titles + artists, number-circle
 * song rows and the full detail sheet (Nepali / Romanized / Tagalog toggle,
 * transpose, scale + beat badges, measured chord-above-lyric rows, YouTube +
 * audio links). */

private val SONG_CATEGORIES = listOf(
    Triple("english", "English", "English Songs"),
    Triple("bhajan", "Bhajan", "भजन"),
    Triple("chorus", "Chorus", "कोरस"),
    Triple("kids", "Baal Chorus", "बाल कोरस"),
)

@Composable
fun SongsScreen(store: ScripturaStore, dark: Boolean) {
    scripturaTheme(dark)
    var mode by remember { mutableStateOf("category") } // category | artist | all | other
    var category by remember { mutableStateOf("bhajan") }
    var artist by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf<List<SongEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var openSong by remember { mutableStateOf<SongEntry?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var showMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        loading = true
        error = null
        try {
            // PERF: the index read parses multi-MB JSON (disk cache first) —
            // keep it off the UI thread so the tab never freezes a frame
            val all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                SongsRepo.songIndex()
            }
            // the web app shows exactly the remote songbook; the 5 built-in
            // seeds only back the offline start. When the songbook could not
            // be reached at all, show the error state instead of 5 orphan
            // rows that look like "all other songs disappeared".
            songs = if (SongsRepo.isRemoteAvailable) {
                all.filter { !it.id.startsWith("s") || it.id.length != 2 }
            } else {
                error = "The songbook could not be reached just now."
                emptyList()
            }
        } catch (e: Exception) {
            error = e.message ?: "Could not load songs"
            songs = emptyList()
        }
        loading = false
    }

    // "Reload library" bypasses the memo + disk cache and refetches everything
    suspend fun reload() {
        loading = true
        error = null
        try {
            val all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                SongsRepo.hardRefresh()
                SongsRepo.songIndex()
            }
            songs = if (SongsRepo.isRemoteAvailable) {
                all.filter { !it.id.startsWith("s") || it.id.length != 2 }
            } else {
                error = "The songbook could not be reached just now."
                emptyList()
            }
        } catch (e: Exception) {
            error = e.message ?: "Could not reload songs"
            songs = emptyList()
        }
        loading = false
    }

    LaunchedEffect(reloadKey) { load() }

    // Warm the lyric books in the background the moment the library is up:
    // by the time a title is tapped the lyrics are already parsed in memory,
    // so the detail screen renders them on its first frame (no loading text).
    // The book the user is actually browsing is warmed FIRST, then the rest
    // in parallel (SongsRepo) — the old sequential warm-up could take one
    // multi-MB fetch per book on a cold first visit (user: "songs are loading
    // too slow in first try and also for lyrics").
    LaunchedEffect(reloadKey) {
        kotlinx.coroutines.delay(150) // let the index render first
        // book parsing is CPU work over multi-MB JSON — keep it off the UI thread
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { SongsRepo.preloadBooks(first = category) }
        }
    }

    // system back closes the songs menu sheet first
    ScBackHandler(enabled = showMenu) { showMenu = false }

    val q = query.trim().lowercase()
    val filtered = remember(songs, mode, category, artist, q) {
        val byMode: List<SongEntry> = when (mode) {
            "all" -> songs.sortedBy { (it.title ?: "").lowercase() }
            "other" -> songs.filter { it.book == "songs" }.sortedBy { (it.title ?: "").lowercase() }
            "artist" -> {
                val base = songs.filter { it.book == "songs" || it.book == "english" || it.book == "tagalog" }
                if (artist == null) base
                else if (artist == "No artist listed") base.filter { it.artists.isEmpty() }
                else base.filter { it.artists.contains(artist) }
            }
            else -> songs.filter { it.book == category }.sortedBy { it.number ?: Int.MAX_VALUE }
        }
        if (q.isEmpty()) byMode else {
            // SEARCH — the user's ranking order (v1.28.0): TITLE matches come
            // first, and among them the songs whose FIRST title word matches
            // the query outrank every other title hit ("make the first title
            // matching word"); ARTIST-name matches are restored ("show for
            // artist names matching like before of this new commit" — the
            // v1.27.0 titles-only filter had dropped them); song NUMBER
            // matches still work (exact or partial). Inside every rank the
            // book's own number order is preserved.
            val numericQuery = q.any { it.isDigit() }
            val words: (String) -> List<String> =
                { it.split(Regex("\\s+")).filter { w -> w.isNotEmpty() } }
            byMode.mapNotNull { s ->
                val t = (s.title ?: "").lowercase()
                val a = s.artists.joinToString(" ").lowercase()
                val num = s.number?.toString()
                val hit = t.contains(q) ||
                    a.contains(q) ||
                    (numericQuery && num != null && num.contains(q))
                if (!hit) null else {
                    val rank = when {
                        words(t).firstOrNull()?.startsWith(q) == true -> 0 // first title word
                        words(t).any { it.startsWith(q) } -> 1             // any title word
                        t.contains(q) -> 2                                  // title substring
                        a.contains(q) -> 3                                  // artist name
                        else -> 4                                           // number only
                    }
                    Triple(rank, s.number ?: Int.MAX_VALUE, s)
                }
            }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
        }
    }
    val artists = remember(songs) {
        songs.filter { it.book == "songs" || it.book == "english" || it.book == "tagalog" }
            .flatMap { it.artists.ifEmpty { listOf("No artist listed") } }
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareBy({ it.key == "No artist listed" }, { it.key }))
            .map { it.key }
    }
    /* v1.39.3: precomputed per-artist song counts — every visible artist row
       used to scan the ENTIRE song list on every recomposition (scroll,
       search typing) = O(rows × songs) per frame on the UI thread. */
    val artistCounts = remember(songs) {
        songs.filter { it.book == "songs" || it.book == "english" || it.book == "tagalog" }
            .flatMap { it.artists.ifEmpty { listOf("No artist listed") } }
            .groupingBy { it }.eachCount()
    }

    val title: String = when (mode) {
        "all" -> ne("All Songs", "सबै भजनहरू")
        "artist" -> artist ?: ne("Artists", "कलाकारहरू")
        "other" -> ne("Other Songs", "अन्य भजनहरू")
        else -> SONG_CATEGORIES.firstOrNull { it.first == category }?.let {
            when (it.first) {
                "english" -> "English Songs"
                "tagalog" -> "Tagalog Songs"
                else -> it.second
            }
        } ?: "Bhajan"
    }
    val totalCount = songs.size

    Box(Modifier.fillMaxSize().background(scColors().background)) {
        Column(Modifier.fillMaxSize()) {
            // header
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(scColors().primary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) { ScSongsIcon(Modifier.size(16.dp), scColors().primary) }
                    Spacer(Modifier.width(10.dp))
                    Text(title, fontFamily = ScDisplay, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = scColors().foreground)
                }
                ScIconButton({ m2, c2 -> ScMenuIcon(m2, c2) }, { showMenu = true }, size = 36.dp)
            }
            // search
            ScTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = if (ScL10n.nepali) "$totalCount भजन खोज्नुहोस्…" else "Search $totalCount songs...",
                leading = { m2, c2 -> ScSearchIcon(m2, c2) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            // category chips (hidden for Tagalog — it lives in the menu sheet)
            if (mode == "category" && category != "tagalog") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scColors().muted.copy(alpha = 0.3f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SONG_CATEGORIES.forEach { (id, label, _) ->
                        val active = category == id
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) scColors().primary else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { category = id; artist = null }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                color = if (active) scColors().primaryFg else scColors().mutedFg,
                            )
                        }
                    }
                }
            }
            if (mode == "artist" && artist != null) {
                Row(
                    Modifier.clickable { artist = null }.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScArrowLeft(Modifier.size(14.dp), scColors().primary)
                    Spacer(Modifier.width(6.dp))
                    Text("All Artists", fontFamily = ScBody, fontSize = 13.sp, color = scColors().primary)
                }
            }
            Text(
                if (mode == "artist" && artist == null) "${artists.size} " + ne("artists", "कलाकार")
                else "${filtered.size} " + ne("songs", "भजनहरू"),
                fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )

            when {
                loading -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(7) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(scColors().muted))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Box(Modifier.size(160.dp, 14.dp).clip(RoundedCornerShape(6.dp)).background(scColors().muted))
                                Spacer(Modifier.height(6.dp))
                                Box(Modifier.size(110.dp, 11.dp).clip(RoundedCornerShape(6.dp)).background(scColors().muted.copy(alpha = 0.6f)))
                            }
                        }
                    }
                }
                error != null && songs.isEmpty() -> Column {
                    ScEmptyState({ m2, c2 -> ScSongsIcon(m2, c2) }, "Could not load the song library", "$error — check your connection and retry, or use the menu → Reload library.")
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        ScButton("Retry", onClick = { scope.launch { load() } }, filled = false)
                    }
                }
                mode == "artist" && artist == null -> LazyColumn(Modifier.fillMaxSize()) {
                    items(artists, key = { it }) { a ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { artist = a; query = "" }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(scColors().primary.copy(alpha = 0.1f))
                                    .padding(1.dp),
                                contentAlignment = Alignment.Center,
                            ) { ScFriendsIcon(Modifier.size(18.dp), scColors().primary) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a, fontFamily = ScBody, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
                                Text(
                                    "${artistCounts[a] ?: 0} songs",
                                    fontFamily = ScBody, fontSize = 12.5.sp, color = scColors().mutedFg,
                                )
                            }
                            ScChevronRight(Modifier.size(16.dp), scColors().mutedFg.copy(alpha = 0.4f))
                        }
                    }
                }
                filtered.isEmpty() -> ScEmptyState({ m2, c2 -> ScSongsIcon(m2, c2) }, ne("No songs found", "कुनै भजन भेटिएन"))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(filtered, key = { it.id }) { s ->
                        SongRow(s) { openSong = s }
                    }
                    item { Spacer(Modifier.height(88.dp)) }
                }
            }
        }

        // menu sheet
        if (showMenu) {
            ScSheet(open = true, onDismiss = { showMenu = false }, title = "Songs") {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    ScSheetRow({ m2, c2 -> ScSongsIcon(m2, c2) }, ne("English Songs", "अङ्ग्रेजी भजनहरू"), mode == "category" && category == "english") { mode = "category"; category = "english"; artist = null; query = ""; showMenu = false }
                    ScSheetRow({ m2, c2 -> ScSongsIcon(m2, c2) }, ne("Tagalog Songs", "टागालोग भजनहरू"), mode == "category" && category == "tagalog") { mode = "category"; category = "tagalog"; artist = null; query = ""; showMenu = false }
                    ScSheetRow({ m2, c2 -> ScSongsIcon(m2, c2) }, ne("Bhajan / Chorus", "भजन / कोरस"), mode == "category" && category != "english" && category != "tagalog") { mode = "category"; if (category == "english" || category == "tagalog") category = "bhajan"; artist = null; query = ""; showMenu = false }
                    ScSheetRow({ m2, c2 -> ScFriendsIcon(m2, c2) }, ne("Artists", "कलाकारहरू"), mode == "artist") { mode = "artist"; artist = null; query = ""; showMenu = false }
                    ScSheetRow({ m2, c2 -> ScSongsIcon(m2, c2) }, ne("All Songs", "सबै भजनहरू"), mode == "all") { mode = "all"; artist = null; query = ""; showMenu = false }
                    ScSheetRow({ m2, c2 -> ScLyricsIcon(m2, c2) }, "Other Songs", mode == "other") { mode = "other"; artist = null; query = ""; showMenu = false }
                    ScSheetRow({ m2, c2 -> ScRefreshIcon(m2, c2) }, "Reload library", false) {
                        showMenu = false
                        scope.launch { reload() }
                    }
                }
            }
        }
    }

    openSong?.let { song ->
        SongDetail(song, onClose = { openSong = null })
    }
}

@Composable
private fun ScSheetRow(icon: @Composable (Modifier, androidx.compose.ui.graphics.Color) -> Unit, label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(Modifier.size(18.dp), if (active) scColors().primary else scColors().mutedFg)
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            fontFamily = ScBody, fontSize = 15.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) scColors().primary else scColors().foreground,
        )
    }
}

@Composable
private fun SongRow(song: SongEntry, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(scColors().primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                song.number?.toString() ?: "♪",
                fontFamily = ScDisplay, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = scColors().primaryFg,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                fontFamily = ScBody, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                color = scColors().foreground, maxLines = 1, lineHeight = 20.sp,
            )
            if (song.artists.isNotEmpty() || song.beat != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (song.artists.isNotEmpty()) {
                        Text(
                            song.artists.joinToString(", "),
                            fontFamily = ScBody, fontSize = 12.5.sp, color = scColors().mutedFg,
                            maxLines = 1,
                        )
                    }
                    if (song.beat != null) {
                        Text(
                            "· ${song.beat}",
                            fontFamily = ScBody, fontSize = 10.5.sp, color = scColors().mutedFg.copy(alpha = 0.6f),
                        )
                    }
                }
            }
        }
        Text(
            song.key ?: "",
            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = scColors().primary.copy(alpha = 0.8f),
            modifier = Modifier.width(34.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        ScChevronRight(Modifier.size(15.dp), scColors().mutedFg.copy(alpha = 0.3f))
    }
}

/* ── song detail (web SongLyricsView parity) ─────────────────────────────
 * Header (back / centered title / ⋮ menu), metadata bar (number circle +
 * book label + in-app YouTube / audio toggles), info bar (Scale |
 * नेपाली·English pill | Beat), centered lyric column, sliders FAB and the
 * settings sheet — pixel-matched to the website. Media plays INSIDE the
 * app: videos embed the youtube-nocookie player (SongVideoPlayer, the same
 * iframe the site uses) and audio streams through the shared
 * AudioStreamPlayer behind a seekable mini-player bar. The
 * chord-above-lyric renderer further below is untouched. */

private val SongYouTubeRed = androidx.compose.ui.graphics.Color(0xFFEF4444)

@Composable
private fun SongDetail(song: SongEntry, onClose: () -> Unit) {
    var songLang by remember { mutableStateOf(if (song.hasNepali) "nepali" else "roman") }
    // web tH sheet state: transpose, auto scroll speed, font size (12..32),
    // show chords toggle — defaults exactly like the web
    var transpose by remember { mutableIntStateOf(0) }
    var autoScroll by remember { mutableIntStateOf(0) }
    var fontSize by remember { mutableIntStateOf(18) }
    var showChords by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var tappedChord by remember { mutableStateOf<String?>(null) }
    var media by remember { mutableStateOf<String?>(null) } // null | "audio" | "video"
    // instant first frame: when the book is already parsed (preloadBooks) the
    // lyrics are available synchronously — the loading state never shows
    var lyrics by remember(song.id) {
        mutableStateOf<com.scriptura.metropulse.songs.SongLyrics?>(SongsRepo.cachedLyrics(song))
    }
    var loading by remember(song.id) { mutableStateOf(SongsRepo.cachedLyrics(song) == null) }
    val scrollState = rememberScrollState()

    /* ── in-app audio (web SongInlineMedia audio mode) ─────────────────── */
    val player = remember(song.id) { com.scriptura.metropulse.audio.createAudioStreamPlayer() }
    var audioPlaying by remember { mutableStateOf(false) }
    var audioPos by remember { mutableStateOf(0f) }
    var audioDur by remember { mutableStateOf(0f) }
    var seeking by remember { mutableStateOf(false) }

    DisposableEffect(song.id) {
        onDispose { runCatching { player.stop() } }
    }
    // the web calls au.play() the moment the audio bar attaches
    LaunchedEffect(media, song.id) {
        if (media == "audio" && song.audioUrl != null) {
            runCatching { player.play(song.audioUrl!!) }
        }
    }
    // timeupdate ticker — position/duration while the bar is open
    LaunchedEffect(media, song.id) {
        if (media == "audio") {
            while (true) {
                val p = runCatching { player.position() }.getOrDefault(0f to 0f)
                if (!seeking) {
                    audioPos = p.first
                    audioDur = p.second
                }
                audioPlaying = runCatching { player.playing }.getOrDefault(false)
                if (audioDur > 0 && audioPos >= audioDur - 0.3f && !audioPlaying) {
                    audioPos = 0f
                    audioPlaying = false
                }
                kotlinx.coroutines.delay(350)
            }
        }
    }

    LaunchedEffect(song.id) {
        // JSON parse + expansion runs off the UI thread; a warmed book is a
        // map lookup and returns before the first frame is even composed
        val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            SongsRepo.lyrics(song)
        }
        lyrics = got
        loading = false
    }

    val baseKey = song.key ?: song.chords.firstOrNull() ?: ""
    val scale = if (baseKey.isEmpty()) "" else transposeChord(baseKey, transpose)
    val beat = song.beat ?: "4/4"
    val bookLabel = when (song.book) {
        "english" -> "English"; "tagalog" -> "Tagalog"; "bhajan" -> "Bhajan"; "chorus" -> "Chorus"; "kids" -> "Baal Chorus"; else -> "Others"
    }
    // web Xz: nepali shows ne||ro; romanized/english shows ro||ne (fallback chain)
    val lines: List<LyricLine> = when (songLang) {
        "nepali" -> lyrics?.nepali?.takeIf { it.isNotEmpty() } ?: lyrics?.roman ?: emptyList()
        else -> lyrics?.roman?.takeIf { it.isNotEmpty() } ?: lyrics?.nepali ?: emptyList()
    }
    val isNepaliScript = songLang == "nepali"

    // web auto-scroll: scrollBy(top: min(speed,10)*0.6) every 40ms
    LaunchedEffect(autoScroll) {
        if (autoScroll > 0) {
            val step = minOf(autoScroll, 10) * 0.6f
            while (true) {
                scrollState.scrollTo(scrollState.value + step.toInt().coerceAtLeast(1))
                kotlinx.coroutines.delay(40)
            }
        }
    }

    fun toggleAudioPlay() {
        val url = song.audioUrl ?: return
        runCatching {
            if (player.playing) {
                player.pause()
            } else if (audioDur > 0 && audioPos >= audioDur - 0.3f) {
                player.play(url) // web: ended → replay from the top
            } else {
                player.resume()
            }
        }
    }

    fun downloadSongText() {
        // web handleDownload — title / meta / inline-bracket lyrics, transposed
        val plain = lines.joinToString("\n") { line ->
            val sb = StringBuilder(line.text)
            line.chords.sortedByDescending { it.first }.forEach { (off, ch) ->
                val safe = off.coerceIn(0, sb.length)
                sb.insert(safe, "[${transposeChord(ch, transpose)}]")
            }
            sb.toString()
        }
        val header = "${song.title}\n$bookLabel${song.number?.let { " #$it" } ?: ""}\n" +
            "Scale: ${scale.ifEmpty { baseKey }} | Beat: $beat\n\n"
        com.scriptura.metropulse.core.shareText(header + plain)
    }

    /* BACK GESTURE (user request: back from the lyrics must return to the
     * songs list at the exact scroll position, never jump to Home): the
     * gesture walks the detail's own stack first — chord popup → settings
     * sheet → ⋮ menu → the detail itself — and only then reaches the App
     * root's handler. The list stays composed underneath the detail, so its
     * LazyColumn keeps the exact scroll offset and song order on return. */
    ScBackHandler(enabled = true) { onClose() }
    ScBackHandler(enabled = menuOpen) { menuOpen = false }
    ScBackHandler(enabled = showSettings) { showSettings = false }
    ScBackHandler(enabled = tappedChord != null) { tappedChord = null }

    Box(Modifier.fillMaxSize().background(scColors().background)) {
        Column(Modifier.fillMaxSize()) {
            // top bar: back / title / ⋮ menu (web wH)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScIconButton({ m2, c2 -> ScArrowLeft(m2, c2) }, onClose, size = 36.dp)
                Text(
                    song.title,
                    fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground, maxLines = 1,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                ScIconButton({ m2, c2 -> ScMoreVertGlyph(m2, c2) }, { menuOpen = !menuOpen }, size = 36.dp)
            }

            // metadata bar: number circle + book + in-app media toggles
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(scColors().primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        song.number?.toString() ?: "♪",
                        fontFamily = ScDisplay, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = scColors().primaryFg,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(bookLabel, fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg)
                Spacer(Modifier.weight(1f))
                if (song.youtube != null) {
                    val videoActive = media == "video"
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (videoActive) SongYouTubeRed.copy(alpha = 0.10f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { media = if (videoActive) null else "video" },
                        contentAlignment = Alignment.Center,
                    ) {
                        ScYoutubeGlyph(
                            Modifier.size(20.dp),
                            if (videoActive) SongYouTubeRed else scColors().mutedFg,
                        )
                    }
                }
                if (song.audioUrl != null) {
                    Spacer(Modifier.width(6.dp))
                    val audioActive = media == "audio"
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (audioActive) scColors().primary.copy(alpha = 0.10f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { media = if (audioActive) null else "audio" },
                        contentAlignment = Alignment.Center,
                    ) {
                        ScVolumeGlyph(
                            Modifier.size(20.dp),
                            if (audioActive) scColors().primary else scColors().mutedFg,
                        )
                    }
                }
            }

            // info bar: Scale | language pill toggle | Beat (web layout)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        scale.ifEmpty { "—" },
                        fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = scColors().foreground,
                    )
                    Text("Scale", fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(scColors().muted.copy(alpha = 0.40f))
                        .padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (song.hasNepali) {
                        LangPill("नेपाली", songLang == "nepali") { songLang = "nepali" }
                    }
                    if (song.hasRoman) {
                        LangPill("English", songLang == "roman") { songLang = "roman" }
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        beat,
                        fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = scColors().foreground,
                    )
                    Text("Beat", fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg)
                }
            }

            // lyrics column (web: centered max-w-2xl, title + artists + rows)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 112.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                Text(
                    song.title,
                    fontFamily = if (isNepaliScript) ScBody else ScDisplay,
                    fontSize = if (isNepaliScript) 22.sp else 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = scColors().foreground,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
                if (song.artists.isNotEmpty()) {
                    Text(
                        song.artists.joinToString(", "),
                        fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                when {
                    loading -> Text("Loading lyrics…", fontFamily = ScBody, fontSize = 14.sp, color = scColors().mutedFg)
                    lines.isEmpty() -> ScEmptyState({ m2, c2 -> ScLyricsIcon(m2, c2) }, "Lyrics not found for this song")
                    else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lines.forEach { line ->
                            ChordLyricRow(
                                line = line,
                                transpose = transpose,
                                fontSize = fontSize.sp,
                                showChords = showChords,
                                isNepaliScript = isNepaliScript,
                                onChordTap = { tappedChord = it },
                            )
                        }
                    }
                }
            }
        }

        // ⋮ dropdown menu (web DropdownMenu: transpose, reset, chords,
        // download, settings)
        if (menuOpen) {
            val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(indication = null, interactionSource = interaction) { menuOpen = false },
            )
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 46.dp, end = 8.dp)
                    .widthIn(min = 210.dp)
                    .shadow(8.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(scColors().card)
                    .border(0.5.dp, scColors().border.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .padding(vertical = 6.dp),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(
                        "TRANSPOSE",
                        fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp, color = scColors().mutedFg,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SongStepperSquare("−") { transpose = (transpose - 1).coerceIn(-11, 11) }
                        Text(
                            if (transpose > 0) "+$transpose" else "$transpose",
                            fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = scColors().foreground,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        SongStepperSquare("+") { transpose = (transpose + 1).coerceIn(-11, 11) }
                    }
                }
                if (transpose != 0) {
                    SongMenuRow({ m2, c2 -> ScRefreshIcon(m2, c2) }, "Reset Transpose") {
                        transpose = 0
                        menuOpen = false
                    }
                }
                SongMenuRow({ m2, c2 -> ScMusicNoteIcon(m2, c2) }, if (showChords) "Hide Chords" else "Show Chords") {
                    showChords = !showChords
                    menuOpen = false
                }
                SongMenuRow({ m2, c2 -> ScDownloadGlyph(m2, c2) }, "Download") {
                    menuOpen = false
                    downloadSongText()
                }
                SongMenuRow({ m2, c2 -> ScSettingsIcon(m2, c2) }, "Settings") {
                    showSettings = true
                    menuOpen = false
                }
            }
        }

        // FAB — web: fixed bottom-right rounded-2xl primary with sliders
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 20.dp)
                .size(48.dp)
                .shadow(8.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(scColors().primary)
                .clickable { showSettings = !showSettings },
            contentAlignment = Alignment.Center,
        ) {
            ScSlidersGlyph(Modifier.size(20.dp), scColors().primaryFg)
        }

        // in-app video panel (web SongInlineMedia video mode) — floating
        // PIP box. Default place: docked bottom-center, fully visible (exactly
        // where the old fixed panel sat — never half off-screen). Drag the
        // header/frame to slide it anywhere, pinch to zoom in/out; while
        // sliding it is clamped to stay completely on screen.
        if (media == "video") {
            val videoId = song.youtube?.let { ytVideoId(it) }
            val density = LocalDensity.current
            var videoOffset by remember(song.id) { mutableStateOf(Offset.Zero) }
            var videoScale by remember(song.id) { mutableStateOf(1f) }
            // false → docked at the default place (bottom-center); the first
            // drag/pinch hands control to the free-floating offset position
            var dragging by remember(song.id) { mutableStateOf(false) }
            var videoBoxPx by remember(song.id) { mutableStateOf(IntSize.Zero) }
            var containerPx by remember(song.id) { mutableStateOf(IntSize.Zero) }

            // shared playback session so the video's audio routes to
            // earphones/Bluetooth (iOS session management)
            LaunchedEffect(media, song.id) { if (media == "video") audioPreparePlayback() }

            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { containerPx = it },
            ) {
                val baseWidthPx = (containerPx.width - with(density) { 24.dp.toPx() }).coerceAtLeast(200f)
                val maxWidthPx = (containerPx.width - with(density) { 8.dp.toPx() }).coerceAtLeast(160f)
                // pinch zoom scales the box; it can never grow past the screen
                val boxWidth = with(density) {
                    (baseWidthPx * videoScale).coerceIn(120f, maxWidthPx).toDp()
                }
                val placement = if (dragging) {
                    Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(videoOffset.x.roundToInt(), videoOffset.y.roundToInt()) }
                } else {
                    // default place like earlier: docked bottom-center, fully visible
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                }
                Column(
                    placement
                        .width(boxWidth)
                        .onSizeChanged { videoBoxPx = it }
                        .pointerInput(song.id) {
                            // drag + pinch on the box frame (the YouTube
                            // surface itself keeps its own touch controls)
                            detectTransformGestures { _, pan, zoom, _ ->
                                videoScale = (videoScale * zoom).coerceIn(0.4f, 2.6f)
                                if (!dragging) {
                                    // leave the docked spot from exactly where it sits
                                    val bw = videoBoxPx.width.toFloat()
                                    val bh = videoBoxPx.height.toFloat()
                                    if (containerPx.width > 0 && bw > 0f) {
                                        videoOffset = Offset(
                                            (containerPx.width - bw) / 2f,
                                            (containerPx.height - bh - with(density) { 14.dp.toPx() }).coerceAtLeast(0f),
                                        )
                                    }
                                    dragging = true
                                }
                                videoOffset += pan
                                // clamp: keep the WHOLE box on screen
                                val bw = videoBoxPx.width.toFloat()
                                val bh = videoBoxPx.height.toFloat()
                                if (containerPx.width > 0 && bw > 0f && bh > 0f) {
                                    val m = with(density) { 8.dp.toPx() }
                                    videoOffset = Offset(
                                        videoOffset.x.coerceIn(m, (containerPx.width - bw - m).coerceAtLeast(m)),
                                        videoOffset.y.coerceIn(m, (containerPx.height - bh - m).coerceAtLeast(m)),
                                    )
                                }
                            }
                        }
                        .shadow(18.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(androidx.compose.ui.graphics.Color.Black)
                        .border(0.5.dp, scColors().border.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            song.title,
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = androidx.compose.ui.graphics.Color.White,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier.clickable { media = null }.padding(horizontal = 4.dp),
                        ) {
                            Text("✕", fontFamily = ScBody, fontSize = 15.sp, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                        }
                    }
                    if (videoId != null) {
                        com.scriptura.metropulse.songs.SongVideoPlayer(
                            videoId,
                            Modifier
                                .padding(6.dp)
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f),
                        )
                    } else {
                        Text(
                            "Open video externally ↗",
                            fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { song.youtube?.let { com.scriptura.metropulse.update.openInBrowser(it) } }
                                .padding(vertical = 22.dp),
                        )
                    }
                }
            }
        }

        // in-app audio bar (web SongInlineMedia audio mode — mini player)
        if (media == "audio") {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.90f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clickable { media = null }) {
                    ScArrowLeft(Modifier.size(20.dp), androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.clickable { toggleAudioPlay() }.padding(2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (audioPlaying) {
                        ScPauseSolidGlyph(Modifier.size(22.dp), androidx.compose.ui.graphics.Color.White)
                    } else {
                        ScPlaySolidGlyph(Modifier.size(22.dp), androidx.compose.ui.graphics.Color.White)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    fmtSongTime(audioPos),
                    fontFamily = ScBody, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(38.dp),
                )
                androidx.compose.material3.Slider(
                    value = if (audioDur > 0) (audioPos / audioDur).coerceIn(0f, 1f) else 0f,
                    onValueChange = {
                        if (audioDur > 0) {
                            seeking = true
                            audioPos = it * audioDur
                        }
                    },
                    onValueChangeFinished = {
                        if (audioDur > 0) runCatching { player.seekTo(audioPos) }
                        seeking = false
                    },
                    colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = androidx.compose.ui.graphics.Color.White,
                        activeTrackColor = androidx.compose.ui.graphics.Color.White,
                        inactiveTrackColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (audioDur > 0) fmtSongTime(audioDur) else "--:--",
                    fontFamily = ScBody, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(38.dp),
                )
            }
        }
    }

    // web tH — settings bottom sheet (2×2 card grid)
    if (showSettings) {
        ScSheet(open = true, onDismiss = { showSettings = false }, title = "Settings") {
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SongSettingCard("Transpose", Modifier.weight(1f)) {
                        SongStepperSquare("−") { transpose = (transpose - 1).coerceIn(-11, 11) }
                        Text(
                            "$transpose",
                            fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = scColors().foreground,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        SongStepperSquare("+") { transpose = (transpose + 1).coerceIn(-11, 11) }
                    }
                    SongSettingCard("Auto Scroll", Modifier.weight(1f)) {
                        SongStepperSquare("−") { autoScroll = (autoScroll - 1).coerceIn(0, 10) }
                        Text(
                            "$autoScroll",
                            fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = scColors().foreground,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        SongStepperSquare("+") { autoScroll = (autoScroll + 1).coerceIn(0, 10) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SongSettingCard("Font Size", Modifier.weight(1f)) {
                        SongStepperSquare("−") { fontSize = (fontSize - 1).coerceIn(12, 32) }
                        Text(
                            "$fontSize",
                            fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = scColors().foreground,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        SongStepperSquare("+") { fontSize = (fontSize + 1).coerceIn(12, 32) }
                    }
                    SongSettingCard("Show Chords", Modifier.weight(1f)) {
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (showChords) scColors().primary else scColors().muted.copy(alpha = 0.5f),
                                )
                                .then(
                                    if (showChords) Modifier else Modifier.border(1.dp, scColors().border, RoundedCornerShape(12.dp)),
                                )
                                .clickable { showChords = !showChords },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (showChords) ScCheckIcon(Modifier.size(16.dp), scColors().primaryFg)
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    // web chord diagram popup (260dp card with the fretboard)
    tappedChord?.let { chord ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { tappedChord = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(scColors().card)
                    .border(1.dp, scColors().border.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
                    .padding(20.dp)
                    .width(260.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        chord,
                        fontFamily = ScBody, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = scColors().foreground,
                        modifier = Modifier.weight(1f),
                    )
                    ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, { tappedChord = null }, size = 32.dp)
                }
                Spacer(Modifier.height(10.dp))
                ChordDiagramPopup(chord)
            }
        }
    }
}

/** YouTube video id from any common url shape (youtu.be, watch?v=, shorts,
 *  embed) — the web ytVideoId() regex. */
internal fun ytVideoId(url: String?): String? =
    Regex("(?:youtu\\.be/|v=|shorts/|embed/)([A-Za-z0-9_-]{11})").find(url ?: "")?.groupValues?.get(1)

private fun fmtSongTime(s: Float): String {
    val t = s.toInt().coerceAtLeast(0)
    return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
}

/* language pill of the info bar — web: rounded-full px-3.5 py-1.5, active
 * bg-primary shadow-sm */
@Composable
private fun LangPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(50))
            .background(if (active) scColors().primary else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = if (active) scColors().primaryFg else scColors().mutedFg,
        )
    }
}

/* ⋮ menu row — icon + label */
@Composable
private fun SongMenuRow(icon: @Composable (Modifier, androidx.compose.ui.graphics.Color) -> Unit, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(Modifier.size(16.dp), scColors().mutedFg)
        Spacer(Modifier.width(12.dp))
        Text(label, fontFamily = ScBody, fontSize = 14.sp, color = scColors().foreground)
    }
}

/* settings card of the web sheet — bg-muted/30 rounded-2xl p-3 with an
 * uppercase label above the controls */
@Composable
private fun SongSettingCard(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scColors().muted.copy(alpha = 0.30f))
            .padding(12.dp),
    ) {
        Text(
            label.uppercase(),
            fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/* [-] / [+] stepper of the web sheet (w-8 h-8 rounded-lg bg-muted) */
@Composable
private fun SongStepperSquare(symbol: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(scColors().muted.copy(alpha = 0.55f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = scColors().foreground)
    }
}

/* ── small glyphs (lucide parity, drawn inline so no icon dep is needed) ── */

@Composable
private fun ScMoreVertGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val r = 2.0.dp.toPx()
        listOf(0.20f, 0.50f, 0.80f).forEach { f ->
            drawCircle(c, r, center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * f))
        }
    }
}

@Composable
private fun ScYoutubeGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val w = size.width
        val h = size.height
        val rectH = w * 0.72f
        val top = (h - rectH) / 2f
        val stroke = 1.8.dp.toPx()
        drawRoundRect(
            color = c,
            topLeft = androidx.compose.ui.geometry.Offset(0f, top),
            size = androidx.compose.ui.geometry.Size(w, rectH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(rectH * 0.34f, rectH * 0.34f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        val tri = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.40f, top + rectH * 0.30f)
            lineTo(w * 0.40f, top + rectH * 0.70f)
            lineTo(w * 0.66f, top + rectH * 0.50f)
            close()
        }
        drawPath(tri, c)
    }
}

@Composable
private fun ScVolumeGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val w = size.width
        val h = size.height
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.06f, h * 0.40f)
            lineTo(w * 0.28f, h * 0.40f)
            lineTo(w * 0.52f, h * 0.20f)
            lineTo(w * 0.52f, h * 0.80f)
            lineTo(w * 0.28f, h * 0.60f)
            lineTo(w * 0.06f, h * 0.60f)
            close()
        }
        drawPath(body, c)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawArc(
            c, startAngle = -55f, sweepAngle = 55f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.34f),
            size = androidx.compose.ui.geometry.Size(w * 0.26f, h * 0.32f),
            style = stroke,
        )
        drawArc(
            c, startAngle = -55f, sweepAngle = 55f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.24f),
            size = androidx.compose.ui.geometry.Size(w * 0.42f, h * 0.52f),
            style = stroke,
        )
    }
}

@Composable
private fun ScSlidersGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val stroke = 2.0.dp.toPx()
        listOf(0.25f, 0.50f, 0.75f).forEachIndexed { i, yf ->
            val y = size.height * yf
            drawLine(
                c,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.12f, y),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.88f, y),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            val kx = when (i) {
                0 -> 0.62f
                1 -> 0.32f
                else -> 0.72f
            }
            drawCircle(c, 3.0.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width * kx, y))
        }
    }
}

@Composable
private fun ScDownloadGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val w = size.width
        val h = size.height
        drawLine(
            c,
            start = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.10f),
            end = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.58f),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        val arrow = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.30f, h * 0.40f)
            lineTo(w * 0.50f, h * 0.60f)
            lineTo(w * 0.70f, h * 0.40f)
        }
        drawPath(arrow, c, style = stroke)
        val tray = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.14f, h * 0.72f)
            lineTo(w * 0.14f, h * 0.88f)
            lineTo(w * 0.86f, h * 0.88f)
            lineTo(w * 0.86f, h * 0.72f)
        }
        drawPath(tray, c, style = stroke)
    }
}

@Composable
private fun ScPlaySolidGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.14f)
            lineTo(size.width * 0.88f, size.height * 0.50f)
            lineTo(size.width * 0.30f, size.height * 0.86f)
            close()
        }
        drawPath(p, c)
    }
}

@Composable
private fun ScPauseSolidGlyph(m: Modifier, c: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(m) {
        val bar = size.width * 0.22f
        drawRoundRect(
            c,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.22f, size.height * 0.12f),
            size = androidx.compose.ui.geometry.Size(bar, size.height * 0.76f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.0.dp.toPx(), 2.0.dp.toPx()),
        )
        drawRoundRect(
            c,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.56f, size.height * 0.12f),
            size = androidx.compose.ui.geometry.Size(bar, size.height * 0.76f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.0.dp.toPx(), 2.0.dp.toPx()),
        )
    }
}

/* chord diagram for the popup — the EXACT chord-diagrams library data
 * (ChordLibrary + ScFretboardDiagram), same artwork as the Chord library */
@Composable
private fun ChordDiagramPopup(chord: String) {
    val parsed = parseChordSymbol(chord)
    if (parsed == null) {
        Text(
            "No guitar diagram available for this chord",
            fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        )
        return
    }
    val (root, quality) = parsed
    val chordData = remember(chord) {
        com.scriptura.metropulse.chords.ChordLibrary.load("guitar", root, quality) as? com.scriptura.metropulse.chords.FrettedChordData
    }
    if (chordData == null) {
        Text(
            "No guitar diagram available for this chord",
            fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        )
        return
    }
    val voicings = chordData.voicings
    var idx by remember(chord) { mutableIntStateOf(0) }
    val v = voicings[idx.coerceIn(0, voicings.size - 1)]
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            com.scriptura.metropulse.chords.voicingLabel(v),
            fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
        )
        Spacer(Modifier.height(8.dp))
        ScFretboardDiagram(voicing = v, instId = "guitar", scale = 0.68f)
        if (voicings.size > 1) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(scColors().muted).clickable { idx = (idx - 1 + voicings.size) % voicings.size }, contentAlignment = Alignment.Center) {
                    Text("‹", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = scColors().foreground)
                }
                Text("Position ${idx + 1} / ${voicings.size}", fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg)
                Box(Modifier.size(30.dp).clip(CircleShape).background(scColors().muted).clickable { idx = (idx + 1) % voicings.size }, contentAlignment = Alignment.Center) {
                    Text("›", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = scColors().foreground)
                }
            }
        }
    }
}

/** "Am7" → ("A","min"); slash bass ignored for the diagram; null when the
 *  suffix has no exact diagram in the library (e.g. m7b5 is not shipped). */
private val SUFFIX_TO_QUALITY = mapOf(
    "" to "maj", "m" to "min", "7" to "7", "maj7" to "maj7", "m7" to "min7",
    "sus4" to "sus4", "sus2" to "sus2", "dim" to "dim", "dim7" to "dim7",
    "aug" to "aug", "6" to "6", "m6" to "min6", "add9" to "add9", "5" to "5",
    "9" to "9", "maj9" to "maj9", "m9" to "min9", "11" to "11", "maj11" to "maj11",
    "m11" to "min11", "13" to "13", "maj13" to "maj13", "m13" to "min13",
    "7sus4" to "7sus4", "7sus2" to "7sus2", "7sus9" to "7sus9", "7b5" to "7b5",
    "7#5" to "7#5", "7b9" to "7b9", "7#9" to "7#9", "7#11" to "7#11",
    "7b13" to "7b13", "aug7" to "aug7", "6/9" to "6/9", "9/6" to "9/6",
    "7alt" to "7alt", "m(maj7)" to "min(maj7)", "m(add9)" to "min(add9)",
)

private fun parseChordSymbol(chord: String): Pair<String, String>? {
    val base = chord.trim().split("/").first()
    val m = Regex("^([A-G][#b]?)(.*)$").find(base) ?: return null
    val rootRaw = m.groupValues[1]
    val root = com.scriptura.metropulse.songs.transposeChord(rootRaw, 0).let { r ->
        when (r) {
            "Db" -> "C#"; "Eb" -> "D#"; "Gb" -> "F#"; "Ab" -> "G#"; "Bb" -> "A#"
            else -> r
        }
    }
    val suffix = m.groupValues[2].trim()
    val quality = SUFFIX_TO_QUALITY[suffix] ?: return null
    return root to quality
}

/* ── chord-above-lyric rendering ─────────────────────────────────────────
 * Deterministic measured layout — the same approach as the web renderer and
 * the flutter_chord reference (song_layout.dart): wrap the lyric line into
 * visual segments that fit the width, then paint every segment as a
 * fixed-height box with the chord names at their measured x above the
 * lyric baseline. Chords can never drop between lyric lines like the old
 * inline-flow attempt did. */

private data class PlacedChord(val x: Float, val label: String)

private data class LaidOutSegment(val text: String, val chords: List<PlacedChord>)

private data class WrapSeg(val text: String, val start: Int)

/** Devanagari combining marks + ZWJ/ZWNJ that must stay glued to their base
 *  consonant — the web uses Intl.Segmenter("ne", grapheme); this is the
 *  commonMain-safe equivalent for chord placement. */
private fun isCombiningMark(c: Char): Boolean = when (c.code) {
    in 0x0900..0x0903, in 0x093A..0x094F, in 0x0951..0x0957, in 0x0962..0x0963,
    0x200C, 0x200D, in 0x1CD0..0x1CF2 -> true
    else -> false
}

/** Moves a chord offset back to the start of its grapheme cluster so the
 *  chord sits above the full syllable, never above a floating vowel sign.
 *  Offsets past the line end stay past the end — the web's exact branch
 *  `g.off >= text.length ? [text.length, text.length] : graphemeSegmenter(...)`
 *  — and empty/negative offsets clamp to 0. Every input is crash-free. */
private fun snapToClusterStart(text: String, idx: Int): Int {
    if (text.isEmpty() || idx <= 0) return 0
    if (idx >= text.length) return text.length
    var i = idx
    while (i > 0 && isCombiningMark(text[i])) i--
    return i
}

private fun measureWidth(measurer: androidx.compose.ui.text.TextMeasurer, s: String, style: TextStyle): Float {
    if (s.isEmpty()) return 0f
    return measurer.measure(
        androidx.compose.ui.text.AnnotatedString(s),
        style,
        maxLines = 1,
        softWrap = false,
    ).size.width.toFloat()
}

/** flutter_chord wrapText: greedy whitespace wrapping; an over-long word is
 *  broken between grapheme clusters so Devanagari conjuncts stay whole.
 *  Char offsets map back exactly to [text]. */
private fun wrapSegments(
    measurer: androidx.compose.ui.text.TextMeasurer,
    text: String,
    style: TextStyle,
    maxWidthPx: Int,
): List<WrapSeg> {
    if (text.isEmpty()) return listOf(WrapSeg("", 0))
    if (measureWidth(measurer, text.trimEnd(), style) <= maxWidthPx) return listOf(WrapSeg(text, 0))

    val pieces = mutableListOf<WrapSeg>()
    val token = Regex("\\s+|\\S+\\s*")
    for (m in token.findAll(text)) {
        val range = m.range
        val value = m.value
        if (measureWidth(measurer, value.trimEnd(), style) <= maxWidthPx) {
            pieces.add(WrapSeg(value, range.first))
            continue
        }
        // break an over-long token into clusters that fit
        var run = StringBuilder()
        var runStart = range.first
        var i = range.first
        while (i <= range.last) {
            var end = i + 1
            while (end <= range.last && isCombiningMark(text[end])) end++
            val cluster = text.substring(i, end)
            if (run.isNotEmpty() && measureWidth(measurer, (run.toString() + cluster).trimEnd(), style) > maxWidthPx) {
                pieces.add(WrapSeg(run.toString(), runStart))
                run = StringBuilder()
                runStart = i
            }
            run.append(cluster)
            i = end
        }
        if (run.isNotEmpty()) pieces.add(WrapSeg(run.toString(), runStart))
    }

    val out = mutableListOf<WrapSeg>()
    var cur = StringBuilder()
    var curStart = 0
    for (piece in pieces) {
        val candidate = cur.toString() + piece.text
        if (cur.isNotEmpty() && measureWidth(measurer, candidate.trimEnd(), style) > maxWidthPx) {
            out.add(WrapSeg(cur.toString().trimEnd(), curStart))
            cur = StringBuilder(piece.text)
            curStart = piece.start
        } else {
            if (cur.isEmpty()) curStart = piece.start
            cur.append(piece.text)
        }
    }
    if (cur.isNotEmpty()) out.add(WrapSeg(cur.toString().trimEnd(), curStart))
    return out
}

/** flutter_chord layoutLine: chords land over their own character, but never
 *  overlap the chord before them. Chords past the line end follow it. */
private fun layoutChordLine(
    measurer: androidx.compose.ui.text.TextMeasurer,
    text: String,
    chords: List<Pair<Int, String>>,
    transpose: Int,
    lyricStyle: TextStyle,
    chordStyle: TextStyle,
    maxWidthPx: Int,
): List<LaidOutSegment> {
    // merge chords sharing an offset into one label ("G B"), snap to clusters
    val merged = mutableListOf<Pair<Int, String>>()
    chords.sortedBy { it.first }.forEach { (off, name) ->
        val idx = snapToClusterStart(text, off)
        val label = transposeChord(name, transpose)
        val last = merged.lastOrNull()
        if (last != null && last.first == idx) {
            merged[merged.size - 1] = idx to last.second + " " + label
        } else {
            merged.add(idx to label)
        }
    }
    val segments = wrapSegments(measurer, text, lyricStyle, maxWidthPx)
    val bySegment = List(segments.size) { mutableListOf<Pair<Int, String>>() }
    merged.forEach { (idx, label) ->
        var segIdx = 0
        for (i in segments.indices.reversed()) {
            if (idx >= segments[i].start) {
                segIdx = i
                break
            }
        }
        bySegment[segIdx].add(idx to label)
    }
    return segments.mapIndexed { i, seg ->
        val placed = mutableListOf<PlacedChord>()
        var prevEnd = 0f
        bySegment[i].forEach { (idx, label) ->
            val local = (idx - seg.start).coerceIn(0, seg.text.length)
            val target = measureWidth(measurer, seg.text.substring(0, local), lyricStyle)
            val w = measureWidth(measurer, label, chordStyle)
            val x = maxOf(target, prevEnd)
            placed.add(PlacedChord(x, label))
            prevEnd = x + w
        }
        LaidOutSegment(seg.text, placed)
    }
}

@Composable
private fun ChordLyricRow(
    line: LyricLine,
    transpose: Int,
    fontSize: androidx.compose.ui.unit.TextUnit,
    showChords: Boolean,
    isNepaliScript: Boolean,
    onChordTap: (String) -> Unit,
) {
    val text = line.text
    val hasChords = showChords && line.chords.isNotEmpty()
    // web: an empty row with no chords reserves fontSize*0.9 of space
    if (text.isBlank() && !hasChords) {
        Box(Modifier.fillMaxWidth().height((fontSize.value * 0.9f).dp))
        return
    }
    if (!hasChords) {
        Text(
            text,
            fontFamily = if (isNepaliScript) ScBody else ScDisplay,
            fontSize = fontSize, lineHeight = fontSize * 1.8f,
            color = scColors().foreground,
        )
        return
    }
    val lyricStyle = TextStyle(
        fontFamily = if (isNepaliScript) ScBody else ScDisplay,
        fontSize = fontSize,
        lineHeight = fontSize * 1.8f,
        color = scColors().foreground,
    )
    val chordSize = maxOf(fontSize.value - 4f, 11f).sp
    val chordStyle = TextStyle(
        fontFamily = ScBody,
        fontSize = chordSize,
        lineHeight = chordSize * 1.4f,
        fontWeight = FontWeight.SemiBold,
        color = scColors().accent,
    )
    val chordRowHeight = (chordSize.value * 1.4f).dp
    val lyricRowHeight = (fontSize.value * 1.8f).dp
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxWidthPx = constraints.maxWidth
        val segments = remember(text, line.chords, transpose, fontSize, maxWidthPx, isNepaliScript) {
            layoutChordLine(measurer, text, line.chords, transpose, lyricStyle, chordStyle, maxWidthPx)
        }
        Column {
            segments.forEach { seg ->
                Box(Modifier.fillMaxWidth().height(chordRowHeight + lyricRowHeight)) {
                    seg.chords.forEach { pc ->
                        val xDp = with(density) { pc.x.toDp() }
                        Text(
                            pc.label,
                            style = chordStyle,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                            modifier = Modifier
                                .offset(x = xDp, y = 0.dp)
                                .clickable { onChordTap(pc.label.substringBefore(' ')) },
                        )
                    }
                    Text(
                        seg.text,
                        style = lyricStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                        modifier = Modifier.offset(y = chordRowHeight),
                    )
                }
            }
        }
    }
}
