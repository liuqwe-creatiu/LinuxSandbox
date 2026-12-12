package com.linuxsandbox.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.linuxsandbox.app.terminal.TerminalEmulator
import com.linuxsandbox.app.terminal.TerminalSession
import kotlin.math.ceil
import kotlin.math.floor

private val TermBg = Color(0xFF101010)
private const val DEFAULT_FG = 0xFFE6E6E6.toInt()
private const val DEFAULT_BG = 0xFF101010.toInt()
private const val SENTINEL = " "

private val PALETTE: IntArray = IntArray(256).also { p ->
    val base = intArrayOf(
        0x000000, 0xCD3131, 0x0DBC79, 0xE5E510, 0x2472C8, 0xBC3FBC, 0x11A8CD, 0xE5E5E5,
        0x666666, 0xF14C4C, 0x23D18B, 0xF5F543, 0x3B8EEA, 0xD670D6, 0x29B8DB, 0xFFFFFF,
    )
    for (i in 0 until 16) p[i] = base[i] or 0xFF000000.toInt()
    val steps = intArrayOf(0, 95, 135, 175, 215, 255)
    for (i in 0 until 216) {
        val r = steps[i / 36]; val g = steps[(i / 6) % 6]; val b = steps[i % 6]
        p[16 + i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    for (i in 0 until 24) {
        val v = 8 + i * 10
        p[232 + i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
}

private fun resolveColor(c: Int, def: Int): Int = when {
    c == TerminalEmulator.DEFAULT -> def
    (c and TerminalEmulator.TRUECOLOR) != 0 -> (c and 0xFFFFFF) or 0xFF000000.toInt()
    else -> PALETTE[c.coerceIn(0, 255)]
}

@Composable
fun TerminalScreen(
    session: TerminalSession,
    onReinstall: () -> Unit,
) {
    val version by session.version.collectAsState()
    val running by session.running.collectAsState()
    val density = LocalDensity.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }

    var fontSp by remember { mutableFloatStateOf(13f) }
    var scrollOffset by remember { mutableIntStateOf(0) }
    var scrollAccum by remember { mutableFloatStateOf(0f) }
    var ctrl by remember { mutableStateOf(false) }
    var alt by remember { mutableStateOf(false) }
    var tfv by remember { mutableStateOf(TextFieldValue(SENTINEL, TextRange(SENTINEL.length))) }
    var canvasW by remember { mutableIntStateOf(0) }
    var canvasH by remember { mutableIntStateOf(0) }

    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    }
    val fontPx = with(density) { fontSp.sp.toPx() }
    paint.textSize = fontPx
    val cellW = paint.measureText("M")
    val fm = paint.fontMetrics
    val cellH = ceil(fm.descent - fm.ascent)
    val baseline = -fm.ascent

    // 根据画布尺寸动态计算行列并 Resize PTY
    LaunchedEffect(canvasW, canvasH, fontSp) {
        if (canvasW > 0 && canvasH > 0) {
            val cols = floor(canvasW / cellW).toInt().coerceAtLeast(10)
            val rows = floor(canvasH / cellH).toInt().coerceAtLeast(4)
            session.resize(cols, rows)
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun send(s: String) {
        scrollOffset = 0
        session.write(s)
    }

    fun sendTyped(text: String) {
        val sb = StringBuilder()
        text.forEach { ch ->
            var c = if (ch == '\n') '\r' else ch
            if (ctrl) {
                val code = when (c) {
                    in 'a'..'z' -> c.code - 96
                    in 'A'..'Z' -> c.code - 64
                    '@', ' ' -> 0
                    '[' -> 27
                    '\\' -> 28
                    ']' -> 29
                    '^' -> 30
                    '_' -> 31
                    '?' -> 127
                    else -> -1
                }
                if (code >= 0) c = code.toChar()
                ctrl = false
            }
            if (alt) { sb.append('\u001b'); alt = false }
            sb.append(c)
        }
        send(sb.toString())
    }

    fun arrow(k: Char) = send(if (session.emulator.appCursorKeys) "\u001bO$k" else "\u001b[$k")

    Column(
        Modifier
            .fillMaxSize()
            .background(TermBg)
            .safeDrawingPadding()
            .imePadding()
    ) {
        // 顶部栏：会话控制
        Row(
            Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                (if (running) "● " else "○ ") + "Debian 13 · PRoot",
                color = if (running) Color(0xFF66BB6A) else Color(0xFFBDBDBD),
                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (running) {
                TextButton(onClick = { session.stop() }) { Text("停止", color = Color(0xFFEF9A9A)) }
            } else {
                TextButton(onClick = { session.start() }) { Text("启动", color = Color(0xFFA5D6A7)) }
            }
            TextButton(onClick = { session.restart() }) { Text("重启", color = Color(0xFF90CAF9)) }
            TextButton(onClick = onReinstall) { Text("重装", color = Color(0xFFBDBDBD)) }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .onSizeChanged { canvasW = it.width; canvasH = it.height }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        focus.requestFocus()
                        keyboard?.show()
                    })
                }
                .pointerInput(cellH) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f) fontSp = (fontSp * zoom).coerceIn(7f, 32f)
                        scrollAccum += pan.y
                        val lines = (scrollAccum / cellH).toInt()
                        if (lines != 0) {
                            scrollAccum -= lines * cellH
                            val max = synchronized(session.emulator.lock) {
                                if (session.emulator.altActive) 0 else session.emulator.scrollback.size
                            }
                            scrollOffset = (scrollOffset + lines).coerceIn(0, max)
                        }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION") version // 订阅刷新
                val canvas = drawContext.canvas.nativeCanvas
                val emu = session.emulator
                synchronized(emu.lock) {
                    val rows = emu.rows
                    val sb = emu.scrollback
                    val offset = if (emu.altActive) 0 else scrollOffset.coerceAtMost(sb.size)
                    for (r in 0 until rows) {
                        val idx = r - offset
                        val line = if (idx < 0) sb.getOrNull(sb.size + idx) else emu.screen.getOrNull(idx)
                        line ?: continue
                        val y = r * cellH
                        val n = minOf(line.size, emu.cols)
                        for (x in 0 until n) {
                            val a = line.attr[x]
                            var fg = resolveColor(line.fg[x], DEFAULT_FG)
                            var bg = resolveColor(line.bg[x], DEFAULT_BG)
                            if ((a and TerminalEmulator.A_BOLD) != 0 && line.fg[x] in 0..7) fg = PALETTE[line.fg[x] + 8]
                            if ((a and TerminalEmulator.A_INVERSE) != 0) { val t = fg; fg = bg; bg = t }
                            val isCursor = offset == 0 && emu.cursorVisible && r == emu.cursorY && x == emu.cursorX
                            if (isCursor) { val t = fg; fg = bg; bg = if (bg == DEFAULT_BG) DEFAULT_FG else bg; if (fg == bg) fg = DEFAULT_BG }
                            if (bg != DEFAULT_BG) {
                                paint.color = bg
                                canvas.drawRect(x * cellW, y, (x + 1) * cellW + 0.5f, y + cellH, paint)
                            }
                            val ch = line.chars[x]
                            if (ch == TerminalEmulator.WIDE_TAIL || ch == ' '.code) continue
                            if ((a and TerminalEmulator.A_HIDDEN) != 0) continue
                            paint.color = if ((a and TerminalEmulator.A_DIM) != 0) (fg and 0x00FFFFFF) or 0x99000000.toInt() else fg
                            paint.isFakeBoldText = (a and TerminalEmulator.A_BOLD) != 0
                            paint.isUnderlineText = (a and TerminalEmulator.A_UNDERLINE) != 0
                            paint.isStrikeThruText = (a and TerminalEmulator.A_STRIKE) != 0
                            paint.textSkewX = if ((a and TerminalEmulator.A_ITALIC) != 0) -0.2f else 0f
                            canvas.drawText(String(Character.toChars(ch)), x * cellW, y + baseline, paint)
                        }
                        paint.isFakeBoldText = false; paint.isUnderlineText = false
                        paint.isStrikeThruText = false; paint.textSkewX = 0f
                    }
                }
            }

            // 隐藏输入框：接收软键盘/输入法（含中文输入法组合输入）
            BasicTextField(
                value = tfv,
                onValueChange = { v ->
                    if (v.composition != null) {
                        tfv = v
                    } else {
                        val t = v.text
                        when {
                            t.length < SENTINEL.length -> send("\u007f".repeat(SENTINEL.length - t.length))
                            t.startsWith(SENTINEL) -> t.substring(SENTINEL.length).let { if (it.isNotEmpty()) sendTyped(it) }
                            else -> sendTyped(t)
                        }
                        tfv = TextFieldValue(SENTINEL, TextRange(SENTINEL.length))
                    }
                },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .align(Alignment.BottomStart)
                    .focusRequester(focus)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.Enter, Key.NumPadEnter -> { send("\r"); true }
                            Key.Backspace -> { send("\u007f"); true }
                            Key.Tab -> { send("\t"); true }
                            Key.Escape -> { send("\u001b"); true }
                            Key.DirectionUp -> { arrow('A'); true }
                            Key.DirectionDown -> { arrow('B'); true }
                            Key.DirectionRight -> { arrow('C'); true }
                            Key.DirectionLeft -> { arrow('D'); true }
                            Key.MoveHome -> { send("\u001b[H"); true }
                            Key.MoveEnd -> { send("\u001b[F"); true }
                            Key.PageUp -> { send("\u001b[5~"); true }
                            Key.PageDown -> { send("\u001b[6~"); true }
                            Key.Delete -> { send("\u001b[3~"); true }
                            else -> {
                                val cp = e.utf16CodePoint
                                if ((e.isCtrlPressed || e.isAltPressed) && cp > 0) {
                                    if (e.isCtrlPressed) ctrl = true
                                    if (e.isAltPressed) alt = true
                                    sendTyped(String(Character.toChars(cp)))
                                    true
                                } else false
                            }
                        }
                    },
            )
        }

        // 扩展按键栏
        Row(
            Modifier.fillMaxWidth().height(44.dp).background(Color(0xFF1C1C1C))
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun key(label: String, active: Boolean = false, onClick: () -> Unit) {
                TextButton(onClick = onClick) {
                    Text(label, color = if (active) Color(0xFF4FC3F7) else Color(0xFFE0E0E0), fontSize = 14.sp)
                }
            }
            key("ESC") { send("\u001b") }
            key("TAB") { send("\t") }
            key("CTRL", ctrl) { ctrl = !ctrl }
            key("ALT", alt) { alt = !alt }
            key("←") { arrow('D') }
            key("↓") { arrow('B') }
            key("↑") { arrow('A') }
            key("→") { arrow('C') }
            key("HOME") { send("\u001b[H") }
            key("END") { send("\u001b[F") }
            key("PGUP") { send("\u001b[5~") }
            key("PGDN") { send("\u001b[6~") }
            key("-") { sendTyped("-") }
            key("/") { sendTyped("/") }
            key("|") { sendTyped("|") }
            key("~") { sendTyped("~") }
            key("^C") { send("\u0003") }
            key("^D") { send("\u0004") }
            key("^Z") { send("\u001a") }
            key("⌨") { focus.requestFocus(); keyboard?.show() }
        }
    }
}
