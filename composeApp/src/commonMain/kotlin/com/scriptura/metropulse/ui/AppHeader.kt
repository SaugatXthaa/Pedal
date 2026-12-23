package com.scriptura.metropulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.BIBLE_ALL_BOOKS
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.BIBLE_NEW_TESTAMENT
import com.scriptura.metropulse.core.BIBLE_OLD_TESTAMENT
import com.scriptura.metropulse.core.BibleBook
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.ui.glassFillBrush

/* App header — exact port of the web Z6: white rounded logo box (the same
 * /icons/icon-512.png the web renders) that toggles the Bible book sidebar,
 * a ne("Search Bible...", "बाइबल खोज्नुहोस्…") pill that opens full search, and the gear that opens
 * the Settings screen (web W6). Shown on the Home and Bible tabs, exactly
 * like the web (Z = daily || read). The strip itself is now Liquid Glass:
 * a translucent fill with a specular sheen so content reads through it. */

@Composable
fun AppHeader(
    dark: Boolean,
    sidebarOpen: Boolean,
    onLogoClick: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    scripturaTheme(dark)
    // MeeTube's top bar (Glass.barTint): the page colour at 70%, never
    // washed out, with a hairline under the strip
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(scColors().background.copy(alpha = 0.70f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        // logo — white rounded box with the app icon; ring when sidebar open
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .border(
                    if (sidebarOpen) 2.dp else 0.dp,
                    if (sidebarOpen) scColors().primary else Color.Transparent,
                    RoundedCornerShape(10.dp),
                )
                .clickable { onLogoClick() }
                .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            ScLogoImage(36.dp)
        }
        // search pill (web: opens the full search overlay) — glass capsule
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .background(glassFillBrush(dark))
                .border(1.dp, glassRimBrush(dark), RoundedCornerShape(50))
                .clickable { onOpenSearch() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScSearchIcon(Modifier.size(15.dp), scColors().mutedFg)
            Text(
                ne("Search Bible...", "बाइबल खोज्नुहोस्…"),
                fontFamily = ScBody, fontSize = 14.sp, color = scColors().mutedFg,
                maxLines = 1,
            )
        }
        // gear — opens the Settings screen (web W6)
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenSettings() },
            contentAlignment = Alignment.Center,
        ) {
            ScSettingsIcon(Modifier.size(17.dp), scColors().mutedFg)
        }
        }
        // hairline under the strip (MeeTube top bar edge)
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (dark) Color(0x14FFFFFF) else Color(0x1A000000)),
        )
    }
}

/* Bible sidebar — exact port of the web S8: 288dp left drawer with the book
 * list (OLD/NEW TESTAMENT) and, once a book is picked, its chapter grid.
 * Picking a chapter opens it in the reader; back returns to the books. */

@Composable
fun BibleSidebar(
    dark: Boolean,
    open: Boolean,
    nepaliNames: Boolean,
    selectedBook: BibleBook?,
    selectedChapter: Int,
    onClose: () -> Unit,
    onSelectChapter: (BibleBook, Int) -> Unit,
) {
    scripturaTheme(dark)
    Box(Modifier.fillMaxSize()) {
        // scrim (web: bg-black/30 backdrop-blur)
        AnimatedVisibility(visible = open) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.30f))
                    .clickable { onClose() },
            )
        }
        // drawer (web aside: w-72 = 288dp, below the 57px header)
        AnimatedVisibility(
            visible = open,
            enter = slideInHorizontally(tween(300)) { -it },
            exit = slideOutHorizontally(tween(300)) { -it },
        ) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .width(288.dp)
                    .background(scColors().card)
                    .padding(vertical = 6.dp),
            ) {
                SidebarContent(selectedBook, selectedChapter, onClose, onSelectChapter, nepaliNames)
            }
        }
    }
}

@Composable
private fun SidebarContent(
    selectedBook: BibleBook?,
    selectedChapter: Int,
    onClose: () -> Unit,
    onSelectChapter: (BibleBook, Int) -> Unit,
    nepaliNames: Boolean,
) {
    // web: opening via the logo shows the book list first (w8); the chapter
    // list (j8) appears only after picking a book
    var chapterFor by remember { mutableStateOf<BibleBook?>(null) }
    val book = chapterFor
    if (book != null) {
        // web j8 — chapter list with back button
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { chapterFor = null }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScArrowLeft(Modifier.size(16.dp), scColors().primary)
            Spacer(Modifier.width(8.dp))
            Text(
                // web ChapterPicker.jsx: chapter-view header follows the bible language
                if (nepaliNames) book.nepali else book.name,
                fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().foreground,
            )
        }
        // chapter grid — bottom clearance so the LAST chapter row is never
        // hidden behind the floating glass pills (user request, IMG_6273)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
            (1..book.chapters).toList().chunked(4).forEach { rowChs ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowChs.forEach { c ->
                        val active = selectedBook?.id == book.id && c == selectedChapter
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) scColors().primary.copy(alpha = 0.14f) else scColors().muted.copy(alpha = 0.5f))
                                .clickable { onSelectChapter(book, c); onClose() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$c",
                                fontFamily = ScBody, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
                                color = scColors().foreground,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            // clears the floating glass tab bar + the navigation bar zone
            Spacer(Modifier.navigationBarsPadding().height(112.dp))
        }
    } else {
        // web w8 — book list (the ne("SELECT BOOK", "पुस्तक छान्नुहोस्") caption is GONE per the user
        // request; OLD TESTAMENT now sits at the very top with no gap above)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
            listOf(
                // web BookSelector.jsx: section labels follow the bible language
                (if (nepaliNames) "पुरानो नियम" else ne("Old Testament", "पुरानो करार")) to BIBLE_OLD_TESTAMENT,
                (if (nepaliNames) "नयाँ नियम" else ne("New Testament", "नयाँ करार")) to BIBLE_NEW_TESTAMENT,
            ).forEach { (label, books) ->
                Text(
                    label.uppercase(),
                    fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp.trackedFor(label), color = scColors().mutedFg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scColors().muted.copy(alpha = 0.4f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
                books.forEach { b ->
                    val active = b.id == selectedBook?.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) scColors().primary.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { chapterFor = b }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ScBibleIcon(Modifier.size(14.dp), scColors().mutedFg)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            // web BookSelector.jsx: names follow the bible language
                            if (nepaliNames) "${b.nepali} (${b.chapters})" else "${b.name} (${b.chapters})",
                            fontFamily = ScBody, fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) scColors().primary else scColors().foreground,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        ScChevronRight(Modifier.size(14.dp), scColors().mutedFg.copy(alpha = 0.5f))
                    }
                }
            }
            // clears the floating glass tab bar + the navigation bar zone
            Spacer(Modifier.navigationBarsPadding().height(112.dp))
        }
    }
}
