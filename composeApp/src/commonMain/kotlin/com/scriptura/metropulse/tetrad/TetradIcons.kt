/* TetradIcons.kt — the Tetrad line-icon set, drawn procedurally on Canvas
   (no bitmap assets): every icon is a white 2px-stroke glyph designed on a
   24×24 grid and scaled to the requested IconSize, matching the stock look. */
package com.scriptura.metropulse.tetrad

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate

enum class TIcon {
    Back, Forward, Up, Down, Close, Plus, Minus, Check, Gear, Search, Tuner,
    Metronome, Looper, Wifi, Bluetooth, Lock, Play, Stop, Record, Undo, Redo,
    Trash, Copy, Paste, Pencil, Grid, Gig, Menu, Folder, FolderPlus, Cloud,
    Star, Info, Download, Refresh, Midi, Display, Footswitch, Pedal, InOut,
    Capture, Archive, Power, Shift, Backspace, Enter, Headphones, Save,
    SaveCheck, SaveArrow, More, ModePreset, ModeScene, Swap, Edit, Spark,
    TrashCross, Chip, StepBack, StepForward, Sync, Brightness, Bolt, Knob,
    Storage, Factory, Timer, Clock, Device, Palette, EqPeak, EqHighPass,
    Chevron, Key, Drive,
    Amp, Cab, EqBars, Wave, Mod, PitchShift, Verb, Split, Mix, Dyn
}

enum class IconSize(val px: Int) {
    Small(16), Medium(24), Large(32), XLarge(44), Tile(40), Compact(20)
}

/* Central painter: icons draw inside `size×size` at (x, y). */
fun DrawScope.icon(it: TIcon, x: Float, y: Float, size: Int, color: Color, strokeW: Float = 2f) {
    val s = size / 24f
    translate(x, y) {
        val stroke = Stroke(width = strokeW * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(build: Path.() -> Unit): Path = Path().apply(build)
        fun Path.line(x0: Number, y0: Number, x1: Number, y1: Number) {
            moveTo(x0.toFloat() * s, y0.toFloat() * s); lineTo(x1.toFloat() * s, y1.toFloat() * s)
        }
        fun Path.dots(vararg pts: Pair<Number, Number>) {
            pts.forEach { (dx, dy) -> addOval(Rect(Offset(dx.toFloat() * s, dy.toFloat() * s), 1.6f * s)) }
        }
        fun stroke(path: Path, c: Color = color, w: Float = strokeW) =
            drawPath(path, c, style = Stroke(w * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        fun fill(path: Path, c: Color = color) = drawPath(path, c)
        when (it) {
            TIcon.Back -> stroke(p { line(15, 5, 8, 12); line(8, 12, 15, 19) })
            TIcon.Forward, TIcon.Chevron -> stroke(p { line(9, 5, 16, 12); line(16, 12, 9, 19) })
            TIcon.Up -> stroke(p { line(5, 15, 12, 8); line(12, 8, 19, 15) })
            TIcon.Down -> stroke(p { line(5, 9, 12, 16); line(12, 16, 19, 9) })
            TIcon.Close -> stroke(p { line(6, 6, 18, 18); line(18, 6, 6, 18) })
            TIcon.Plus -> stroke(p { line(12, 5, 12, 19); line(5, 12, 19, 12) })
            TIcon.Minus -> stroke(p { line(5, 12, 19, 12) })
            TIcon.Check -> stroke(p { line(4, 12.5f, 9.5f, 18.5f); line(9.5f, 18.5f, 20, 5.5f) })
            TIcon.Gear -> {
                stroke(p {
                    addOval(Rect(Offset(12 * s, 12 * s), 4.5f * s))
                })
                stroke(p {
                    for (i in 0 until 8) {
                        val a = (i * 45.0 * kotlin.math.PI / 180.0)
                        val r0 = 6.8 * s; val r1 = 9.2 * s
                        line((12 + r0 * kotlin.math.cos(a)).toFloat(), (12 + r0 * kotlin.math.sin(a)).toFloat(),
                            (12 + r1 * kotlin.math.cos(a)).toFloat(), (12 + r1 * kotlin.math.sin(a)).toFloat())
                    }
                })
            }
            TIcon.Search -> {
                stroke(p { addOval(Rect(Offset(10.5f * s, 10.5f * s), 5.5f * s)) })
                stroke(p { line(15, 15, 20, 20) })
            }
            TIcon.Tuner -> {
                stroke(p { line(3, 12, 21, 12) })
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 3f * s)) })
                stroke(p { line(12, 9, 12, 4) })
            }
            TIcon.Metronome -> {
                stroke(p {
                    moveTo(8 * s, 21 * s); lineTo(12 * s, 3 * s); lineTo(16 * s, 21 * s); close()
                })
                stroke(p { line(9.5f, 14, 17, 6) })
            }
            TIcon.Looper -> {
                stroke(p {
                    addOval(Rect(Offset(12 * s, 12 * s), 7f * s))
                }, w = 2.4f)
                fill(p { moveTo(17 * s, 7 * s); lineTo(21.5f * s, 9 * s); lineTo(17.5f * s, 11.5f * s); close() })
            }
            TIcon.Wifi -> {
                stroke(p {
                    addArc(Rect(Offset(5 * s, 7 * s), 9f * s), -135f, 90f)
                    addArc(Rect(Offset(8.5f * s, 10.5f * s), 5.5f * s), -135f, 90f)
                })
                fill(p { addOval(Rect(Offset(11f * s, 17.5f * s), 1.9f * s)) })
            }
            TIcon.Bluetooth -> stroke(p {
                line(12, 2.5f, 12, 21.5f); line(12, 2.5f, 17, 7); line(7.5f, 16.5f, 17, 7)
                line(7.5f, 7.5f, 16.5f, 17); line(12, 21.5f, 16.5f, 17)
            })
            TIcon.Lock -> {
                stroke(p {
                    addArc(Rect(Offset(8.2f * s, 4f * s), 3.9f * s), 180f, 180f)
                    line(8.2f, 8, 8.2f, 11); line(15.8f, 8, 15.8f, 11)
                })
                fill(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(6 * s, 11 * s), Size(12f * s, 10f * s)), CornerRadius(2f * s)
                        )
                    )
                })
            }
            TIcon.Play -> fill(p { moveTo(7 * s, 4.5f * s); lineTo(20 * s, 12 * s); lineTo(7 * s, 19.5f * s); close() })
            TIcon.Stop -> fill(p {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(6 * s, 6 * s), Size(12f * s, 12f * s)), CornerRadius(1.5f * s)
                    )
                )
            })
            TIcon.Record -> fill(p { addOval(Rect(Offset(12 * s, 12 * s), 8f * s)) })
            TIcon.Undo, TIcon.Redo -> {
                // arc ring with a head; Redo is the horizontal mirror
                val start = if (it == TIcon.Undo) -30f else -10f
                val sweep = if (it == TIcon.Undo) 220f else -220f
                stroke(p {
                    addArc(Rect(Offset(5f * s, 5f * s), Size(13f * s, 13f * s)), start, sweep)
                })
                val hx = if (it == TIcon.Undo) 17.5f else 6.5f
                val hx2 = if (it == TIcon.Undo) 18.5f else 5.5f
                val hx3 = if (it == TIcon.Undo) 12.5f else 11.5f
                fill(p {
                    moveTo(hx * s, 2.5f * s); lineTo(hx2 * s, 8.5f * s); lineTo(hx3 * s, 8f * s); close()
                })
            }
            TIcon.Trash -> {
                stroke(p { line(4.5f, 7, 19.5f, 7); line(9, 7, 9, 4.5f); line(15, 7, 15, 4.5f); line(15, 4.5f, 9, 4.5f) })
                stroke(p {
                    moveTo(6.5f * s, 7 * s); lineTo(7.5f * s, 20 * s); lineTo(16.5f * s, 20 * s); lineTo(17.5f * s, 7 * s)
                })
                stroke(p { line(10.2f, 10, 10.2f, 17); line(13.8f, 10, 13.8f, 17) })
            }
            TIcon.Copy -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(9 * s, 9 * s), Size(11f * s, 11f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
                stroke(p {
                    moveTo(5 * s, 15 * s); lineTo(4 * s, 15 * s)
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(4 * s, 4 * s), Size(11f * s, 11f * s)), CornerRadius(1.5f * s)
                        )
                    )
                    lineTo(4 * s, 15 * s)
                })
            }
            TIcon.Paste -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(5 * s, 5 * s), Size(14f * s, 16f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
                fill(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(9 * s, 2.5f * s), Size(6f * s, 5f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
            }
            TIcon.Pencil, TIcon.Edit -> {
                stroke(p {
                    moveTo(4.5f * s, 19.5f * s); lineTo(6 * s, 14.5f * s); lineTo(16.5f * s, 4 * s)
                    lineTo(20 * s, 7.5f * s); lineTo(9.5f * s, 18 * s); close()
                })
                if (it == TIcon.Edit) stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(2.5f * s, 2.5f * s), Size(19f * s, 19f * s)), CornerRadius(2f * s)
                        )
                    )
                })
            }
            TIcon.Grid -> stroke(p {
                line(4, 9, 20, 9); line(4, 15, 20, 15); line(9, 4, 9, 20); line(15, 4, 15, 20)
            })
            TIcon.Gig -> stroke(p {
                line(4, 7.5f, 20, 7.5f); line(4, 12, 20, 12); line(4, 16.5f, 20, 16.5f)
                fill(p { addOval(Rect(Offset(8 * s, 7.5f * s), 1.7f * s)) })
                fill(p { addOval(Rect(Offset(16 * s, 12 * s), 1.7f * s)) })
                fill(p { addOval(Rect(Offset(8 * s, 16.5f * s), 1.7f * s)) })
            })
            TIcon.Menu -> stroke(p { line(4, 6, 20, 6); line(4, 12, 20, 12); line(4, 18, 20, 18) })
            TIcon.Folder -> fill(p {
                moveTo(3 * s, 6 * s); lineTo(9 * s, 6 * s); lineTo(11 * s, 8.5f * s); lineTo(21 * s, 8.5f * s)
                lineTo(21 * s, 19 * s); lineTo(3 * s, 19 * s); close()
            })
            TIcon.FolderPlus -> {
                TIcon.Folder.let { f ->
                    stroke(p {
                        moveTo(3 * s, 6 * s); lineTo(9 * s, 6 * s); lineTo(11 * s, 8.5f * s); lineTo(21 * s, 8.5f * s)
                        lineTo(21 * s, 19 * s); lineTo(3 * s, 19 * s); close()
                    })
                }
                stroke(p { line(12, 11, 12, 17); line(9, 14, 15, 14) })
            }
            TIcon.Cloud -> stroke(p {
                addArc(Rect(Offset(5 * s, 8 * s), Size(9f * s, 9f * s)), 130f, 200f)
                addArc(Rect(Offset(9 * s, 5 * s), Size(10f * s, 10f * s)), 150f, 160f)
                line(5.2f, 17, 18.6f, 17)
            })
            TIcon.Star -> stroke(p {
                moveTo(12 * s, 3.5f * s); lineTo(14.6f * s, 9 * s); lineTo(20.5f * s, 9.8f * s)
                lineTo(16.2f * s, 13.9f * s); lineTo(17.3f * s, 19.8f * s); lineTo(12 * s, 17 * s)
                lineTo(6.7f * s, 19.8f * s); lineTo(7.8f * s, 13.9f * s); lineTo(3.5f * s, 9.8f * s)
                lineTo(9.4f * s, 9 * s); close()
            })
            TIcon.Info -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 8f * s)) })
                fill(p { addOval(Rect(Offset(12 * s, 7.6f * s), 1.4f * s)) })
                stroke(p { line(12, 11, 12, 16.6f) })
            }
            TIcon.Download -> {
                stroke(p { line(12, 4, 12, 15); line(7, 10.5f, 12, 15.5f); line(12, 15.5f, 17, 10.5f) })
                stroke(p { line(4.5f, 19.5f, 19.5f, 19.5f) })
            }
            TIcon.Refresh -> {
                stroke(p { addArc(Rect(Offset(4.5f * s, 4.5f * s), Size(15f * s, 15f * s)), 40f, 280f) })
                val head = Path().apply {
                    moveTo(19.5f * s, 3f * s); lineTo(20.5f * s, 9.5f * s); lineTo(14 * s, 8.5f * s); close()
                }
                fill(head)
            }
            TIcon.Midi -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(3.5f * s, 6 * s), Size(17f * s, 12f * s)), CornerRadius(2f * s)
                        )
                    )
                })
                stroke(p { dots(7f to 10f, 12f to 10f, 17f to 10f, 7f to 14f, 12f to 14f, 17f to 14f) })
            }
            TIcon.Display -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(3 * s, 4 * s), Size(18f * s, 13f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
                stroke(p { line(9, 21, 15, 21); line(12, 17, 12, 21) })
            }
            TIcon.Footswitch -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(7 * s, 3 * s), Size(10f * s, 15f * s)), CornerRadius(2.5f * s)
                        )
                    )
                })
                stroke(p { line(7, 8, 17, 8) })
                stroke(p { line(5, 21, 19, 21) })
            }
            TIcon.Pedal -> stroke(p {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(5 * s, 6 * s), Size(14f * s, 13f * s)), CornerRadius(2f * s)
                    )
                )
                line(9, 6, 9, 19)
            })
            TIcon.InOut -> {
                stroke(p { line(4, 8, 17, 8); line(14, 5, 17.5f, 8); line(17.5f, 8, 14, 11) })
                stroke(p { line(20, 16, 7, 16); line(10, 13, 6.5f, 16); line(6.5f, 16, 10, 19) })
            }
            TIcon.Capture -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 8.5f * s)) })
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 4f * s)) })
            }
            TIcon.Archive -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(4 * s, 5 * s), Size(16f * s, 5f * s)), CornerRadius(1.5f * s)
                        )
                    )
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(5 * s, 10 * s), Size(14f * s, 10f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
                stroke(p { line(10, 13.5f, 14, 13.5f) })
            }
            TIcon.Power -> {
                stroke(p { addArc(Rect(Offset(5.5f * s, 5.5f * s), Size(13f * s, 13f * s)), -60f, 300f) })
                stroke(p { line(12, 3, 12, 12) })
            }
            TIcon.Shift -> fill(p {
                moveTo(12 * s, 3.5f * s); lineTo(19 * s, 10.5f * s); lineTo(15.5f * s, 10.5f * s)
                lineTo(15.5f * s, 15.5f * s); lineTo(8.5f * s, 15.5f * s); lineTo(8.5f * s, 10.5f * s)
                lineTo(5 * s, 10.5f * s); close()
                lineTo(8.5f * s, 15.5f * s); lineTo(8.5f * s, 20 * s); lineTo(15.5f * s, 20 * s)
                lineTo(15.5f * s, 15.5f * s); close()
            })
            TIcon.Backspace -> stroke(p {
                moveTo(8 * s, 5 * s); lineTo(21 * s, 5 * s); lineTo(21 * s, 19 * s); lineTo(8 * s, 19 * s)
                lineTo(3 * s, 12 * s); close()
                line(11, 9, 16.5f, 15); line(16.5f, 9, 11, 15)
            })
            TIcon.Enter -> stroke(p {
                line(19, 5, 19, 13); line(19, 13, 6, 13); line(9.5f, 9.5f, 6, 13); line(6, 13, 9.5f, 16.5f)
            })
            TIcon.Headphones -> stroke(p {
                addArc(Rect(Offset(4 * s, 5 * s), Size(16f * s, 16f * s)), 180f, 180f)
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(4 * s, 13 * s), Size(4.5f * s, 7f * s)), CornerRadius(1.5f * s)
                    )
                )
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(15.5f * s, 13 * s), Size(4.5f * s, 7f * s)), CornerRadius(1.5f * s)
                    )
                )
            })
            TIcon.Save, TIcon.SaveCheck, TIcon.SaveArrow -> {
                stroke(p {
                    moveTo(4 * s, 4 * s); lineTo(16 * s, 4 * s); lineTo(20 * s, 8 * s); lineTo(20 * s, 20 * s)
                    lineTo(4 * s, 20 * s); close()
                    line(8, 4, 8, 9); line(8, 9, 15, 9); line(15, 9, 15, 4)
                    line(8, 20, 8, 14); line(8, 14, 16, 14); line(16, 14, 16, 20)
                })
                if (it == TIcon.SaveCheck) stroke(p { line(9.5f, 16.5f, 11.5f, 18.5f); line(11.5f, 18.5f, 15, 14.5f) })
                if (it == TIcon.SaveArrow) stroke(p { line(12, 13, 12, 19); line(9.5f, 16.5f, 12, 19); line(12, 19, 14.5f, 16.5f) })
            }
            TIcon.More -> fill(p { dots(12f to 5f, 12f to 12f, 12f to 19f) })
            TIcon.ModePreset -> stroke(p {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(5 * s, 5 * s), Size(14f * s, 14f * s)), CornerRadius(1.5f * s)
                    )
                )
            })
            TIcon.ModeScene -> stroke(p {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(3 * s, 3 * s), Size(8f * s, 8f * s)), CornerRadius(1.5f * s)
                    )
                )
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(13 * s, 3 * s), Size(8f * s, 8f * s)), CornerRadius(1.5f * s)
                    )
                )
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(3 * s, 13 * s), Size(8f * s, 8f * s)), CornerRadius(1.5f * s)
                    )
                )
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        Rect(Offset(13 * s, 13 * s), Size(8f * s, 8f * s)), CornerRadius(1.5f * s)
                    )
                )
            })
            TIcon.Swap -> {
                stroke(p { line(4, 8.5f, 17, 8.5f); line(14, 5.5f, 17.5f, 8.5f); line(17.5f, 8.5f, 14, 11.5f) })
                stroke(p { line(20, 15.5f, 7, 15.5f); line(10, 12.5f, 6.5f, 15.5f); line(6.5f, 15.5f, 10, 18.5f) })
            }
            TIcon.Spark -> fill(p {
                moveTo(12 * s, 2.5f * s); lineTo(14 * s, 9.5f * s); lineTo(21.5f * s, 12 * s)
                lineTo(14 * s, 14.5f * s); lineTo(12 * s, 21.5f * s); lineTo(10 * s, 14.5f * s)
                lineTo(2.5f * s, 12 * s); lineTo(10 * s, 9.5f * s); close()
            })
            TIcon.TrashCross -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(6 * s, 6 * s), Size(12f * s, 14f * s)), CornerRadius(1.5f * s)
                        )
                    )
                    line(9.5f, 6, 9.5f, 4); line(9.5f, 4, 14.5f, 4); line(14.5f, 4, 14.5f, 6)
                })
                stroke(p { line(9.5f, 10, 14.5f, 15.5f); line(14.5f, 10, 9.5f, 15.5f) })
            }
            TIcon.Chip -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(6.5f * s, 6.5f * s), Size(11f * s, 11f * s)), CornerRadius(1f * s)
                        )
                    )
                })
                stroke(p {
                    dots(9f to 3.5f, 12f to 3.5f, 15f to 3.5f, 9f to 20.5f, 12f to 20.5f, 15f to 20.5f)
                    dots(3.5f to 9f, 3.5f to 12f, 3.5f to 15f, 20.5f to 9f, 20.5f to 12f, 20.5f to 15f)
                })
            }
            TIcon.StepBack -> {
                fill(p { moveTo(8 * s, 6 * s); lineTo(18 * s, 6 * s); lineTo(18 * s, 18 * s); lineTo(8 * s, 18 * s); close() })
                fill(p { moveTo(4 * s, 6 * s); lineTo(6.5f * s, 6 * s); lineTo(6.5f * s, 18 * s); lineTo(4 * s, 18 * s); close() })
            }
            TIcon.StepForward -> {
                fill(p { moveTo(16 * s, 6 * s); lineTo(6 * s, 6 * s); lineTo(6 * s, 18 * s); lineTo(16 * s, 18 * s); close() })
                fill(p { moveTo(20 * s, 6 * s); lineTo(17.5f * s, 6 * s); lineTo(17.5f * s, 18 * s); lineTo(20 * s, 18 * s); close() })
            }
            TIcon.Sync -> {
                stroke(p { addArc(Rect(Offset(4.5f * s, 4.5f * s), Size(15f * s, 15f * s)), 130f, 160f) })
                stroke(p { addArc(Rect(Offset(4.5f * s, 4.5f * s), Size(15f * s, 15f * s)), -50f, 160f) })
                val h1 = Path().apply { moveTo(18.5f * s, 3f * s); lineTo(19.5f * s, 8f * s); lineTo(14.5f * s, 7.5f * s); close() }
                val h2 = Path().apply { moveTo(5.5f * s, 21f * s); lineTo(4.5f * s, 16f * s); lineTo(9.5f * s, 16.5f * s); close() }
                fill(h1); fill(h2)
            }
            TIcon.Brightness -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 4.5f * s)) })
                stroke(p {
                    for (i in 0 until 8) {
                        val a = (i * 45.0 * kotlin.math.PI / 180.0)
                        line((12 + 7.2 * kotlin.math.cos(a)).toFloat(), (12 + 7.2 * kotlin.math.sin(a)).toFloat(),
                            (12 + 9.4 * kotlin.math.cos(a)).toFloat(), (12 + 9.4 * kotlin.math.sin(a)).toFloat())
                    }
                })
            }
            TIcon.Bolt -> fill(p {
                moveTo(13.5f * s, 2.5f * s); lineTo(6 * s, 13 * s); lineTo(11 * s, 13 * s)
                lineTo(10 * s, 21.5f * s); lineTo(18 * s, 10 * s); lineTo(12.5f * s, 10 * s); close()
            })
            TIcon.Knob -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 8f * s)) })
                stroke(p { line(12, 12, 12, 6) })
            }
            TIcon.Storage -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(4 * s, 4 * s), Size(16f * s, 16f * s)), CornerRadius(1.5f * s)
                        )
                    )
                    line(4, 9, 20, 9); line(4, 15, 20, 15)
                })
                fill(p { dots(7.5f to 6.5f, 16.5f to 6.5f, 7.5f to 12f, 16.5f to 12f, 7.5f to 17.5f, 16.5f to 17.5f) })
            }
            TIcon.Factory -> {
                stroke(p {
                    moveTo(4 * s, 20 * s); lineTo(4 * s, 9 * s); lineTo(10 * s, 13 * s); lineTo(10 * s, 9 * s)
                    lineTo(16 * s, 13 * s); lineTo(16 * s, 9 * s); lineTo(20 * s, 9 * s); lineTo(20 * s, 20 * s); close()
                })
            }
            TIcon.Timer -> {
                stroke(p { addOval(Rect(Offset(12 * s, 13 * s), 8f * s)) })
                stroke(p { line(12, 13, 12, 8.5f); line(12, 13, 15.5f, 15) })
                stroke(p { line(9.5f, 2.5f, 14.5f, 2.5f); line(12, 2.5f, 12, 5) })
            }
            TIcon.Clock -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 8.5f * s)) })
                stroke(p { line(12, 7, 12, 12); line(12, 12, 15.5f, 14) })
            }
            TIcon.Device -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(6 * s, 3 * s), Size(12f * s, 18f * s)), CornerRadius(2f * s)
                        )
                    )
                    line(10, 18.5f, 14, 18.5f)
                })
            }
            TIcon.Palette -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 8.5f * s)) })
                stroke(p { dots(8.5f to 9f, 12f to 7.5f, 15.5f to 9f, 16.5f to 13f) })
                stroke(p { addArc(Rect(Offset(7.5f * s, 9 * s), Size(9f * s, 9f * s)), 20f, 90f) })
            }
            TIcon.EqPeak -> stroke(p {
                line(3, 19, 21, 19)
                moveTo(3 * s, 19 * s)
                cubicTo(8 * s, 19 * s, 9 * s, 5 * s, 12 * s, 5 * s)
                cubicTo(15 * s, 5 * s, 16 * s, 19 * s, 21 * s, 19 * s)
            })
            TIcon.EqHighPass -> stroke(p {
                line(3, 19, 21, 19)
                moveTo(3 * s, 5 * s)
                lineTo(8 * s, 5 * s)
                cubicTo(14 * s, 5 * s, 14 * s, 19 * s, 21 * s, 19 * s)
            })
            TIcon.Key -> {
                stroke(p { addOval(Rect(Offset(8 * s, 8 * s), 4.5f * s)) })
                stroke(p { line(11.2f, 11.2f, 19, 19); line(19, 19, 19, 16); line(16, 16, 16, 19) })
            }
            TIcon.Dyn -> {
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 7.5f * s)) })
                fill(p { addOval(Rect(Offset(12 * s, 12 * s), 3.2f * s)) })
            }
            TIcon.Drive -> stroke(p {
                moveTo(3 * s, 14 * s)
                cubicTo(6 * s, 4 * s, 9 * s, 4 * s, 12 * s, 12 * s)
                cubicTo(15 * s, 20 * s, 18 * s, 20 * s, 21 * s, 10 * s)
            })
            TIcon.Amp -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(3 * s, 6 * s), Size(18f * s, 12f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
                stroke(p { line(6.5f, 12, 10.5f, 12); line(6.5f, 15, 10.5f, 15); line(13.5f, 12, 17.5f, 12); line(13.5f, 15, 17.5f, 15) })
            }
            TIcon.Cab -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(4 * s, 4 * s), Size(16f * s, 16f * s)), CornerRadius(1.5f * s)
                        )
                    )
                })
                stroke(p { addOval(Rect(Offset(12 * s, 12 * s), 5.5f * s)) })
                fill(p { addOval(Rect(Offset(12 * s, 12 * s), 1.8f * s)) })
            }
            TIcon.EqBars -> {
                stroke(p {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(3 * s, 8 * s), Size(18f * s, 3f * s)), CornerRadius(1f * s)
                        )
                    )
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(Offset(3 * s, 13.5f * s), Size(18f * s, 3f * s)), CornerRadius(1f * s)
                        )
                    )
                })
            }
            TIcon.Wave -> stroke(p {
                moveTo(3 * s, 12 * s)
                cubicTo(6 * s, 5 * s, 9 * s, 5 * s, 12 * s, 12 * s)
                cubicTo(15 * s, 19 * s, 18 * s, 19 * s, 21 * s, 12 * s)
            })
            TIcon.Mod -> stroke(p {
                line(3, 16, 6, 16); line(6, 8, 9, 8); line(9, 16, 12, 16)
                line(12, 8, 15, 8); line(15, 16, 18, 16); line(18, 8, 21, 8)
            })
            TIcon.PitchShift -> {
                stroke(p { line(5, 17, 5, 7); line(5, 7, 9, 10.5f) })
                stroke(p { line(19, 7, 19, 17); line(19, 17, 15, 13.5f) })
            }
            TIcon.Verb -> {
                stroke(p {
                    moveTo(3 * s, 19 * s); lineTo(7 * s, 10 * s); lineTo(11 * s, 19 * s)
                    moveTo(12 * s, 19 * s); lineTo(15.5f * s, 12 * s); lineTo(19 * s, 19 * s)
                    moveTo(19.5f * s, 19 * s); lineTo(21.5f * s, 15 * s)
                })
            }
            TIcon.Split -> {
                stroke(p { line(3, 12, 9, 12); line(9, 12, 15, 6); line(9, 12, 15, 18) })
                stroke(p { line(17, 6, 21, 6); line(17, 18, 21, 18) })
            }
            TIcon.Mix -> {
                stroke(p { line(3, 6, 9, 6); line(3, 18, 9, 18) })
                stroke(p { line(9, 6, 15, 12); line(9, 18, 15, 12); line(15, 12, 21, 12) })
            }
        }
    }
}

