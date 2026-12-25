package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.LocalScriptura
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.ScripturaColors

/* Scriptura shared UI primitives — direct ports of the web app's Tailwind
 * patterns: rounded-2xl cards on card surface, pill chips, uppercase gold
 * section labels, Crimson Pro display headings, Inter body text. */

@Composable
fun scColors(): ScripturaColors = LocalScriptura.current

/* Section header: 4px gold icon + font-display lg semibold (web: flex items-center gap-2 mb-4) */
@Composable
fun ScSectionHeader(title: String, icon: @Composable (Modifier, Color) -> Unit = { _, _ -> }) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon(Modifier.size(16.dp).padding(0.dp), scColors().accent)
        Text(
            " ",
            style = TextStyle(fontSize = 2.sp),
        )
        Text(
            title,
            fontFamily = ScDisplay,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = scColors().foreground,
        )
    }
}

/* rounded-2xl Liquid Glass card — the app-wide card surface is now a
 * translucent glass platter with a specular rim + top sheen (iOS 26/27
 * Liquid Glass language). Same 16dp radius and same child layout as the
 * previous opaque card — screens keep their structure untouched. */
@Composable
fun ScCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    GlassSurface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

/* Uppercase gold label — web: text-[10px] uppercase tracking-[0.2em] text-accent */
@Composable
fun ScGoldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        fontFamily = ScBody,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.sp.trackedFor(text),
        color = scColors().accent,
    )
}

/* Pill chip — web: px-3 py-1.5 rounded-full text-xs font-semibold */
@Composable
fun ScChip(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) scColors().primary else scColors().muted.copy(alpha = 0.5f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            fontFamily = ScBody,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) scColors().primaryFg else scColors().mutedFg,
        )
    }
}

/* Small round icon button — web: w-9 h-9 rounded-lg hover:bg-muted */
@Composable
fun ScIconButton(
    icon: @Composable (Modifier, Color) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color? = null,
) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        icon(Modifier.size(size * 0.55f), tint ?: scColors().mutedFg)
    }
}

/* Primary action button — web: bg-primary text-primary-foreground rounded-xl */
@Composable
fun ScButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    height: Dp = 40.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    val base = modifier
        .height(height)
        .clip(shape)
        .background(if (filled) scColors().primary else Color.Transparent)
    val clickable = if (filled) {
        base.clickable { onClick() }
    } else {
        base.border(1.dp, scColors().border, shape).clickable { onClick() }
    }
    Box(
        clickable.padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = ScBody,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) scColors().primaryFg else scColors().foreground,
        )
    }
}

/* Text field — web: h-10 bg-muted/40 border-border/30 rounded-xl font-body */
@Composable
fun ScTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: @Composable ((Modifier, Color) -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(scColors().muted.copy(alpha = 0.4f))
            .border(1.dp, scColors().border.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke(Modifier.size(16.dp), scColors().mutedFg)
        if (leading != null) Box(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = ScBody,
                fontSize = 15.sp,
                color = scColors().foreground,
            ),
            cursorBrush = SolidColor(scColors().accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            fontFamily = ScBody,
                            fontSize = 15.sp,
                            color = scColors().mutedFg,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

/* Bottom sheet container (web: rounded-t-3xl bg-background shadow-2xl) —
 * now a Liquid Glass sheet: translucent platter + specular top rim over a
 * readable backing tint. The sheet clears the system navigation bar
 * (gesture area) — without navigationBarsPadding the last menu rows were
 * hidden under it — and long sheets scroll instead of clipping. */
@Composable
fun ScSheet(open: Boolean, onDismiss: () -> Unit, title: String?, content: @Composable () -> Unit) {
    if (!open) return
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            GlassSurface(
                Modifier.fillMaxWidth(),
                shape = sheetShape,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(scColors().background.copy(alpha = 0.72f))
                        /* v1.39.3: CONSUME taps inside the sheet — the old
                         * `clickable(enabled = false) {}` installed NO pointer
                         * handling at all, so taps on the sheet's blank/text
                         * areas bubbled to the scrim and dismissed the sheet
                         * mid-read (e.g. the App Updates sheet closing when
                         * tapping its explanation text). */
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                ) {
                    if (title != null) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                title,
                                fontFamily = ScBody,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scColors().mutedFg,
                            )
                            ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, onDismiss)
                        }
                    }
                    content()
                }
            }
        }
    }
}

/* Empty state — web: icon in muted rounded square + title + hint */
@Composable
fun ScEmptyState(
    icon: @Composable (Modifier, Color) -> Unit,
    title: String,
    hint: String? = null,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(scColors().muted),
            contentAlignment = Alignment.Center,
        ) {
            icon(Modifier.size(28.dp), scColors().mutedFg)
        }
        Text(
            title,
            fontFamily = ScDisplay,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = scColors().foreground,
            modifier = Modifier.padding(top = 14.dp),
        )
        if (hint != null) {
            Text(
                hint,
                fontFamily = ScBody,
                fontSize = 13.sp,
                color = scColors().mutedFg,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
            )
        }
    }
}

/* Progress bar — web: h-2 bg-muted rounded-full + bg-accent fill */
@Composable
fun ScProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(scColors().muted),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(height)
                .clip(RoundedCornerShape(50))
                .background(scColors().accent),
        )
    }
}

/** Horizontal divider used between sections (web: h-px bg-border). */
@Composable
fun ScDivider(alpha: Float = 1f) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(scColors().border.copy(alpha = alpha)),
    )
}
