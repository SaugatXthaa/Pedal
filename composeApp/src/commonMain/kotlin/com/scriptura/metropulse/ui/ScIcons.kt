package com.scriptura.metropulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale

/* Scriptura app icons — hand-drawn 24×24 vector paths matching the web app's
 * Lucide-style inline SVGs (home, book-open, music, users, guitar …).
 * Stroke-based so they tint cleanly in both themes.
 * Path strokes run through [pathBlock]; direct draws (circles, rects) go
 * through [block] so each runs on the right receiver. */

private fun scStroke(w: Float = 1.8f, cap: StrokeCap = StrokeCap.Round) =
    Stroke(width = w, cap = cap, join = StrokeJoin.Round)

@Composable
private fun scDraw(modifier: Modifier, tint: Color, pathBlock: Path.() -> Unit = {}, block: DrawScope.() -> Unit = {}) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            if (pathBlock != {}) {
                drawPath(Path().apply(pathBlock), tint, style = scStroke())
            }
            block()
        }
    }
}

@Composable fun ScHomeIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 10.5f); lineTo(12f, 3.5f); lineTo(20f, 10.5f)
    moveTo(6f, 9.5f); lineTo(6f, 20f); lineTo(18f, 20f); lineTo(18f, 9.5f)
    moveTo(10f, 20f); lineTo(10f, 14.5f); lineTo(14f, 14.5f); lineTo(14f, 20f)
})

@Composable fun ScBibleIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(12f, 6.5f)
    cubicTo(10.5f, 5f, 8f, 4.2f, 4f, 4.2f)
    lineTo(4f, 19.2f)
    cubicTo(8f, 19.2f, 10.5f, 20f, 12f, 21f)
    cubicTo(13.5f, 20f, 16f, 19.2f, 20f, 19.2f)
    lineTo(20f, 4.2f)
    cubicTo(16f, 4.2f, 13.5f, 5f, 12f, 6.5f)
    close()
    moveTo(12f, 6.5f); lineTo(12f, 21f)
})

@Composable fun ScSongsIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(9f, 18f); lineTo(9f, 5.5f); lineTo(20f, 3.5f); lineTo(20f, 16f)
}, {
    drawCircle(c, 2.6f, Offset(6.4f, 18f), style = scStroke())
    drawCircle(c, 2.6f, Offset(17.4f, 16f), style = scStroke())
})

@Composable fun ScFriendsIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(2.8f, 20f)
    cubicTo(2.8f, 15.8f, 5.4f, 13.6f, 9f, 13.6f)
    cubicTo(12.6f, 13.6f, 15.2f, 15.8f, 15.2f, 20f)
}, {
    drawCircle(c, 3.4f, Offset(9f, 7.6f), style = scStroke())
    // second person
    drawArc(
        c, 180f, 180f, false,
        topLeft = Offset(16f, 4.4f), size = Size(6f, 7.6f),
        style = scStroke(),
    )
    drawPath(
        Path().apply {
            moveTo(17.4f, 14.2f)
            cubicTo(19.8f, 15f, 21.2f, 16.9f, 21.2f, 20f)
        }, c, style = scStroke(),
    )
})

@Composable fun ScGuitarIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(13.4f, 9.6f); lineTo(19.6f, 3.4f)
    moveTo(17.8f, 2f); lineTo(22f, 6.2f)
    moveTo(18.6f, 4.6f); lineTo(20.2f, 3f)
    moveTo(20f, 6f); lineTo(21.6f, 4.4f)
}, {
    drawCircle(c, 4.1f, Offset(8.2f, 16.2f), style = scStroke())
    drawCircle(c, 2.7f, Offset(11.6f, 11.4f), style = scStroke())
})

@Composable fun ScBookmarkIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(6.5f, 3.5f); lineTo(17.5f, 3.5f); lineTo(17.5f, 20.5f); lineTo(12f, 15.5f); lineTo(6.5f, 20.5f); close()
})

@Composable fun ScCopyIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(5f, 15f)
}, {
    drawRoundRect(c, topLeft = Offset(9f, 9f), size = Size(11f, 12f), cornerRadius = CornerRadius(2f), style = scStroke())
    drawRoundRect(c, topLeft = Offset(4f, 3f), size = Size(11f, 12f), cornerRadius = CornerRadius(2f), style = scStroke())
})

@Composable fun ScShareIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 12f); lineTo(15f, 4f); lineTo(15f, 20f); close()
    moveTo(15f, 12f); lineTo(21f, 12f)
})

@Composable fun ScCrossRefIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 6f); lineTo(12f, 6f); lineTo(12f, 18f); lineTo(4f, 18f); close()
    moveTo(7f, 6f); lineTo(7f, 18f)
    moveTo(15f, 9f); lineTo(21f, 9f); lineTo(21f, 15f); lineTo(15f, 15f); close()
    moveTo(17.5f, 9f); lineTo(17.5f, 15f)
})

@Composable fun ScNoteIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(5f, 3.5f); lineTo(19f, 3.5f); lineTo(19f, 20.5f); lineTo(5f, 20.5f); close()
    moveTo(8.5f, 8f); lineTo(15.5f, 8f)
    moveTo(8.5f, 12f); lineTo(15.5f, 12f)
    moveTo(8.5f, 16f); lineTo(12.5f, 16f)
})

@Composable fun ScHighlightIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(14.5f, 3.5f); lineTo(20.5f, 9.5f); lineTo(9f, 21f); lineTo(3f, 21f); lineTo(3f, 15f); close()
    moveTo(12f, 6f); lineTo(18f, 12f)
})

@Composable fun ScPlayIcon(m: Modifier, c: Color) {
    Canvas(m) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(7f, 4.5f); lineTo(20f, 12f); lineTo(7f, 19.5f); close()
            }, c)
        }
    }
}

@Composable fun ScPauseIcon(m: Modifier, c: Color) {
    Canvas(m) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawRoundRect(c, topLeft = Offset(6f, 4.5f), size = Size(4.2f, 15f), cornerRadius = CornerRadius(1.2f))
            drawRoundRect(c, topLeft = Offset(13.8f, 4.5f), size = Size(4.2f, 15f), cornerRadius = CornerRadius(1.2f))
        }
    }
}

@Composable fun ScChevronRight(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f)
})

@Composable fun ScChevronDown(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(5f, 9f); lineTo(12f, 16f); lineTo(19f, 9f)
})

@Composable fun ScArrowLeft(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(19f, 12f); lineTo(5f, 12f)
    moveTo(11f, 5f); lineTo(4f, 12f); lineTo(11f, 19f)
})

@Composable fun ScSearchIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(15.8f, 15.8f); lineTo(21f, 21f)
}, {
    drawCircle(c, 7f, Offset(10.5f, 10.5f), style = scStroke())
})

@Composable fun ScMenuIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 6.5f); lineTo(20f, 6.5f)
    moveTo(4f, 12f); lineTo(20f, 12f)
    moveTo(4f, 17.5f); lineTo(20f, 17.5f)
})

@Composable fun ScBellIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(6f, 9.5f)
    cubicTo(6f, 5.9f, 8.7f, 3.2f, 12f, 3.2f)
    cubicTo(15.3f, 3.2f, 18f, 5.9f, 18f, 9.5f)
    lineTo(18f, 14f); lineTo(20f, 17.5f); lineTo(4f, 17.5f); lineTo(6f, 14f); close()
    moveTo(10f, 20.5f); lineTo(14f, 20.5f)
})

@Composable fun ScBellOffIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(6f, 9.5f)
    cubicTo(6f, 5.9f, 8.7f, 3.2f, 12f, 3.2f)
    cubicTo(15.3f, 3.2f, 18f, 5.9f, 18f, 9.5f)
    lineTo(18f, 14f); lineTo(20f, 17.5f); lineTo(4f, 17.5f); lineTo(6f, 14f); close()
    moveTo(10f, 20.5f); lineTo(14f, 20.5f)
    moveTo(3f, 3f); lineTo(21f, 21f)
})

@Composable fun ScPlusIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(12f, 5f); lineTo(12f, 19f)
    moveTo(5f, 12f); lineTo(19f, 12f)
})

@Composable fun ScCloseIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(6f, 6f); lineTo(18f, 18f)
    moveTo(18f, 6f); lineTo(6f, 18f)
})

@Composable fun ScCheckIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4.5f, 12.5f); lineTo(9.5f, 17.5f); lineTo(19.5f, 6.5f)
})

@Composable fun ScClockIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f)
}, {
    drawCircle(c, 8.5f, Offset(12f, 12f), style = scStroke())
})

@Composable fun ScRefreshIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(20f, 5f); lineTo(20f, 10f); lineTo(15f, 10f)
    moveTo(19.4f, 10f)
    cubicTo(18.5f, 7f, 15.6f, 4.8f, 12f, 4.8f)
    cubicTo(7.9f, 4.8f, 4.5f, 8f, 4.5f, 12f)
    cubicTo(4.5f, 16f, 7.9f, 19.2f, 12f, 19.2f)
    cubicTo(14.9f, 19.2f, 17.4f, 17.6f, 18.6f, 15.3f)
})

@Composable fun ScTrendingIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(3f, 17f); lineTo(9f, 11f); lineTo(13f, 15f); lineTo(21f, 7f)
    moveTo(15f, 7f); lineTo(21f, 7f); lineTo(21f, 13f)
})

@Composable fun ScChartIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 20f); lineTo(4f, 10f)
    moveTo(10f, 20f); lineTo(10f, 4f)
    moveTo(16f, 20f); lineTo(16f, 13f)
    moveTo(21f, 20f); lineTo(3f, 20f)
})

@Composable fun ScHeartIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(12f, 20.5f)
    cubicTo(12f, 20.5f, 3.5f, 15.5f, 3.5f, 9.5f)
    cubicTo(3.5f, 6.5f, 5.9f, 4.5f, 8.5f, 4.5f)
    cubicTo(10f, 4.5f, 11.3f, 5.3f, 12f, 6.5f)
    cubicTo(12.7f, 5.3f, 14f, 4.5f, 15.5f, 4.5f)
    cubicTo(18.1f, 4.5f, 20.5f, 6.5f, 20.5f, 9.5f)
    cubicTo(20.5f, 15.5f, 12f, 20.5f, 12f, 20.5f)
    close()
})

@Composable fun ScSettingsIcon(m: Modifier, c: Color) = scDraw(m, c, {
    // a proper settings COG — 8 teeth around a ring, one closed toothed
    // outline + a stroked center hole. The old drawing (8 rays around a
    // circle) read as a sun/brightness dial, not a gear.
    val teeth = 8
    val rIn = 6.8f
    val rOut = 9.3f
    val step = 360f / teeth
    val tooth = step * 0.40f
    val outBox = androidx.compose.ui.geometry.Rect(12f - rOut, 12f - rOut, 12f + rOut, 12f + rOut)
    val inBox = androidx.compose.ui.geometry.Rect(12f - rIn, 12f - rIn, 12f + rIn, 12f + rIn)
    fun px(r: Float, deg: Float): Offset {
        // kotlin.math only — java.lang.Math is JVM-only and commonMain must
        // compile for iOS too (see the earlier String.format/Math.pow fix)
        val rad = deg * kotlin.math.PI / 180.0
        return Offset(12f + (r * kotlin.math.cos(rad)).toFloat(), 12f + (r * kotlin.math.sin(rad)).toFloat())
    }
    val start = px(rOut, -tooth / 2)
    moveTo(start.x, start.y)
    for (i in 0 until teeth) {
        val s = i * step - tooth / 2
        val e = i * step + tooth / 2
        if (i > 0) lineTo(px(rOut, s).x, px(rOut, s).y)   // radial flank up
        arcTo(outBox, s, tooth, false)                     // tooth top arc
        lineTo(px(rIn, e).x, px(rIn, e).y)                 // radial flank down
        arcTo(inBox, e, step - tooth, false)               // ring arc to next tooth
    }
    close()                                                // last radial flank
}, {
    drawCircle(c, 3.2f, Offset(12f, 12f), style = scStroke())
})


@Composable fun ScMusicNoteIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(9f, 18.5f); lineTo(9f, 5f); lineTo(19f, 3.4f); lineTo(19f, 16.5f)
}, {
    drawCircle(c, 2.5f, Offset(6.6f, 18.5f), style = scStroke())
    drawCircle(c, 2.5f, Offset(16.6f, 16.5f), style = scStroke())
})

@Composable fun ScLyricsIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 4.5f); lineTo(20f, 4.5f)
    moveTo(4f, 9.5f); lineTo(16f, 9.5f)
    moveTo(4f, 14.5f); lineTo(20f, 14.5f)
    moveTo(4f, 19.5f); lineTo(13f, 19.5f)
})

/* picture (verse image / share-as-image) */
@Composable fun ScImageIcon(m: Modifier, c: Color) = scDraw(m, c, {
    addRoundRect(androidx.compose.ui.geometry.RoundRect(3f, 4f, 21f, 20f, 3f, 3f))
}, {
    drawCircle(c, 1.9f, androidx.compose.ui.geometry.Offset(8.6f, 9.6f), style = scStroke())
    drawPath(
        Path().apply {
            moveTo(3.5f, 16.8f)
            lineTo(8.5f, 12.2f)
            lineTo(12.5f, 15.8f)
            lineTo(16f, 12.8f)
            lineTo(20.5f, 17.2f)
        },
        c,
        style = scStroke(),
    )
})

/* vertical three dots — the saved-note context menu affordance */
@Composable fun ScMoreIcon(m: Modifier, c: Color) = scDraw(m, c, {}, {
    val dot = 1.3f
    drawCircle(c, dot, Offset(12f, 5.5f))
    drawCircle(c, dot, Offset(12f, 12f))
    drawCircle(c, dot, Offset(12f, 18.5f))
})

/* pencil — edit note */
@Composable fun ScEditIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(4f, 20f); lineTo(4.6f, 16.4f); lineTo(15.8f, 5.2f)
    cubicTo(16.6f, 4.4f, 17.9f, 4.4f, 18.7f, 5.2f)
    cubicTo(19.5f, 6f, 19.5f, 7.3f, 18.7f, 8.1f)
    lineTo(7.5f, 19.3f); close()
    moveTo(14.4f, 6.6f); lineTo(17.3f, 9.5f)
})

/* trash — delete note (reference menu: red destructive row) */
@Composable fun ScTrashIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(5f, 7f); lineTo(19f, 7f)
    moveTo(9.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(15.2f, 7f); lineTo(8.8f, 7f); close()
    moveTo(6.5f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 7f)
    moveTo(10.2f, 10.5f); lineTo(10.2f, 16.5f)
    moveTo(13.8f, 10.5f); lineTo(13.8f, 16.5f)
})


/* speaker — the ONE Audio Bible icon (user request: "use a same icon for
 * audio bible"): the reader top-bar control AND the global mini player tile */
@Composable fun ScSpeakerIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(11f, 4.5f); lineTo(6.5f, 8.5f); lineTo(3.5f, 8.5f); lineTo(3.5f, 15.5f); lineTo(6.5f, 15.5f); lineTo(11f, 19.5f); close()
}, {
    drawArc(c, startAngle = -46f, sweepAngle = 92f, useCenter = false,
        topLeft = Offset(11.6f, 7.4f), size = Size(6.6f, 9.2f), style = scStroke())
    drawArc(c, startAngle = -42f, sweepAngle = 84f, useCenter = false,
        topLeft = Offset(14.6f, 4.6f), size = Size(9.4f, 14.8f), style = scStroke())
})

/* stompbox — the pedalboard tile (Home Quick Access → Full Rig pedals):
 * a compact effects-pedal footprint — chassis, two control knobs, LED and
 * the footswitch the player stomps on */
@Composable fun ScPedalIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(7f, 3.5f); lineTo(17f, 3.5f); lineTo(17f, 20.5f); lineTo(7f, 20.5f); close()
}, {
    // two rotary knobs
    drawCircle(c, 2.1f, Offset(9.9f, 7.2f), style = scStroke())
    drawCircle(c, 2.1f, Offset(14.1f, 7.2f), style = scStroke())
    // knob pointers
    drawLine(c, Offset(9.9f, 5.6f), Offset(9.9f, 7.2f), strokeWidth = 1.6f, cap = StrokeCap.Round)
    drawLine(c, Offset(14.1f, 5.6f), Offset(14.1f, 7.2f), strokeWidth = 1.6f, cap = StrokeCap.Round)
    // LED
    drawCircle(c, 0.9f, Offset(12f, 12.6f))
    // footswitch
    drawCircle(c, 2.6f, Offset(12f, 17f), style = scStroke())
})

/* ear — the ear-training quiz tile (Home Quick Access + Music Theory): the
 * Lucide-style ear — outer helix, inner curve and the lobe */
@Composable fun ScEarIcon(m: Modifier, c: Color) = scDraw(m, c, {
    moveTo(5f, 9f)
    cubicTo(5f, 5.7f, 7.7f, 3f, 11f, 3f)
    cubicTo(14.3f, 3f, 17f, 5.7f, 17f, 9f)
    cubicTo(17f, 11.3f, 15.9f, 12.6f, 14.7f, 13.8f)
    cubicTo(13.7f, 14.9f, 13f, 15.9f, 13f, 17.5f)
    cubicTo(13f, 19.4f, 11.4f, 21f, 9.5f, 21f)
    cubicTo(7.6f, 21f, 6f, 19.4f, 6f, 17.5f)
    moveTo(9f, 9f)
    cubicTo(9f, 7.3f, 10.3f, 6f, 12f, 6f)
    cubicTo(13.7f, 6f, 15f, 7.3f, 15f, 9f)
    cubicTo(15f, 10.6f, 13.6f, 11.1f, 12.6f, 12.1f)
})
