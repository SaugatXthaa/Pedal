package com.scriptura.metropulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI

/* Hand-drawn vector icons matching the METROPULSE reference artwork
 * (the web app's inline SVGs, ported to Canvas paths). Every icon is drawn
 * in its own design space and uniformly scaled to the composable size. */

private fun stroke(w: Float, cap: StrokeCap = StrokeCap.Round) =
    Stroke(width = w, cap = cap, join = StrokeJoin.Round)

@Composable
fun FadersIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(9f, 4.5f); lineTo(9f, 19.5f)
                moveTo(15.5f, 4.5f); lineTo(15.5f, 19.5f)
            }, tint, style = stroke(1.7f))
            drawCircle(tint, 2.2f, Offset(9f, 9.5f), style = stroke(1.7f))
            drawCircle(tint, 2.2f, Offset(15.5f, 14.5f), style = stroke(1.7f))
        }
    }
}

@Composable
fun PulseWaveIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 20f, size.height / 12f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(1.5f, 7f); lineTo(4.5f, 7f); lineTo(6.4f, 2.8f); lineTo(9.1f, 11.2f); lineTo(11f, 7f); lineTo(18f, 7f)
            }, tint, style = stroke(1.6f))
        }
    }
}

@Composable
fun HamburgerIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(20f, 17f)
            }, tint, style = stroke(1.8f))
        }
    }
}

@Composable
fun GearIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawCircle(tint, 6.6f, Offset(12f, 12f), style = stroke(1.5f))
            for (i in 0 until 8) {
                val a = ((i * 45) * PI / 180.0).toFloat()
                drawLine(tint,
                    Offset(12f + 6.6f * cos(a), 12f + 6.6f * sin(a)),
                    Offset(12f + 9.4f * cos(a), 12f + 9.4f * sin(a)),
                    strokeWidth = 1.5f, cap = StrokeCap.Round)
            }
            drawCircle(tint, 3f, Offset(12f, 12f), style = stroke(1.5f))
        }
    }
}

@Composable
fun SpeakerIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(11f, 5f); lineTo(6f, 9f); lineTo(3f, 9f); lineTo(3f, 15f); lineTo(6f, 15f); lineTo(11f, 19f); close()
            }, tint, style = stroke(1.7f))
            drawPath(Path().apply {
                moveTo(15.2f, 8.6f)
                cubicTo(17.6f, 9.6f, 17.6f, 14.4f, 15.2f, 15.4f)
            }, tint, style = stroke(1.7f))
            drawPath(Path().apply {
                moveTo(18.6f, 5.4f)
                cubicTo(22.5f, 9.2f, 22.5f, 14.8f, 18.6f, 18.6f)
            }, tint, style = stroke(1.7f))
        }
    }
}

@Composable
fun PlayTriangleIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close()
            }, tint)
        }
    }
}

@Composable
fun PauseBarsIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(7f, 5f); lineTo(11f, 5f); lineTo(11f, 19f); lineTo(7f, 19f); close()
                moveTo(13f, 5f); lineTo(17f, 5f); lineTo(17f, 19f); lineTo(13f, 19f); close()
            }, tint)
        }
    }
}

@Composable
fun NoteIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawCircle(tint, 2.9f, Offset(10.5f, 17f), style = stroke(1.7f))
            drawPath(Path().apply {
                moveTo(13.4f, 17f); lineTo(13.4f, 5.6f)
                cubicTo(15.7f, 6f, 17.4f, 7.1f, 18.2f, 9f)
            }, tint, style = stroke(1.7f))
        }
    }
}

@Composable
fun ChevronDownIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }, tint, style = stroke(2.4f))
        }
    }
}

@Composable
fun BackArrowIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(19f, 12f); lineTo(5f, 12f)
                moveTo(12f, 19f); lineTo(5f, 12f); lineTo(12f, 5f)
            }, tint, style = stroke(1.9f))
        }
    }
}

@Composable
fun CheckIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply { moveTo(20f, 6f); lineTo(9f, 17f); lineTo(4f, 12f) }, tint, style = stroke(2.4f))
        }
    }
}

@Composable
fun ExpandIcon(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(Path().apply {
                moveTo(15f, 3f); lineTo(21f, 3f); lineTo(21f, 9f)
                moveTo(9f, 21f); lineTo(3f, 21f); lineTo(3f, 15f)
                moveTo(21f, 3f); lineTo(14f, 10f)
                moveTo(3f, 21f); lineTo(10f, 14f)
            }, tint, style = stroke(2f))
        }
    }
}

@Composable
fun PreviewPlayIcon(modifier: Modifier, tint: Color, playing: Boolean) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawCircle(tint, 8.6f, Offset(12f, 12f), style = stroke(1.7f))
            if (playing) {
                drawPath(Path().apply {
                    moveTo(10f, 8.5f); lineTo(10f, 15.5f)
                    moveTo(14f, 8.5f); lineTo(14f, 15.5f)
                }, tint, style = stroke(1.7f))
            } else {
                drawPath(Path().apply {
                    moveTo(10f, 8.2f); lineTo(15.4f, 12f); lineTo(10f, 15.8f); close()
                }, tint)
            }
        }
    }
}


private fun cos(a: Float): Float = kotlin.math.cos(a)
private fun sin(a: Float): Float = kotlin.math.sin(a)
