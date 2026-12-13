package com.veritas.dashboard

import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val BG = Color(0xFF050B18)
private val CardC = Color(0xFF0B1527)
private val LineC = Color(0xFF1B2A44)
private val Green = Color(0xFF00F58A)
private val Red = Color(0xFFFF3B5C)
private val Amber = Color(0xFFFFC107)
private val Blue = Color(0xFF4DA3FF)
private val Dim = Color(0xFF8A97B0)

fun idr(v: Long): String =
    (if (v < 0) "-" else "") + "Rp" + NumberFormat.getIntegerInstance(Locale("id", "ID")).format(abs(v))
private fun idrS(v: Long) = (if (v >= 0) "+" else "") + idr(v)
private fun f2(d: Double) = String.format(Locale.US, "%.2f", d)
private fun pnlColor(v: Long) = if (v >= 0) Green else Red

@Composable
private fun Panel(mod: Modifier = Modifier, border: Color = LineC, content: @Composable ColumnScope.() -> Unit) =
    Column(
        mod.clip(RoundedCornerShape(12.dp)).background(CardC)
            .border(1.dp, border, RoundedCornerShape(12.dp)).padding(12.dp),
        content = content
    )

@Composable
private fun Btn(text: String, color: Color, mod: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Box(
        mod.clip(RoundedCornerShape(8.dp)).background(if (enabled) color else LineC)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (color == Amber || color == Green) Color.Black else Color.White,
            fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }

@Composable
private fun Chip(text: String, color: Color, filled: Boolean = false) =
    Text(
        text, color = if (filled) Color.Black else color, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(5.dp))
            .background(if (filled) color else Color.Transparent)
            .border(1.dp, color, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
    )

@Composable
private fun Stat(label: String, value: String, color: Color, mod: Modifier) =
    Panel(mod) {
        Text(label, color = Dim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    }

@Composable
fun DashboardScreen(vm: TradingViewModel = viewModel()) {
    val s by vm.state.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(s.msg) { s.msg?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.clearMsg() } }
    val clock by produceState(Pair("--:--:--", 0)) {
        val f = DateTimeFormatter.ofPattern("HH:mm:ss")
        while (true) {
            value = Pair(LocalTime.now(ZoneId.of("Asia/Jakarta")).format(f), ZonedDateTime.now(ZoneOffset.UTC).hour)
            delay(500)
        }
    }
    val utc = clock.second
    val sessions = listOf(
        "SYD" to (utc >= 21 || utc < 6), "ASIA" to (utc in 0..8),
        "LON" to (utc in 7..15), "NY" to (utc in 12..20)
    )
    val fl = s.floating

    Column(
        Modifier.fillMaxSize().background(BG).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("VFX", color = Blue, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                    modifier = Modifier.border(2.dp, Blue, RoundedCornerShape(8.dp)).padding(6.dp))
                Spacer(Modifier.width(8.dp))
                Text("XAUUSD", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(f2(s.price), color = Green, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                    Text("${clock.first} WIB", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                sessions.forEach { (n, on) -> Chip(n, if (on) Green else Dim, on) }
                Spacer(Modifier.weight(1f))
                Chip(if (s.live) "LIVE" else "SIM", if (s.live) Green else Amber, true)
            }
        }

        // Profit berjalan
        Panel(Modifier.fillMaxWidth()) {
            Row {
                Text("PROFIT BERJALAN", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("${s.positions.size} posisi aktif", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Text(idrS(fl), color = pnlColor(fl), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.CenterHorizontally))
            Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${if (s.floatingPips >= 0) "+" else ""}${s.floatingPips} pips", color = pnlColor(fl), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("${if (s.pctBalance >= 0) "+" else ""}${f2(s.pctBalance)}% saldo", color = pnlColor(fl), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text("HARI INI", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
            val today = s.realized + fl
            Text(idrS(today), color = pnlColor(today), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.CenterHorizontally))
        }

        // Posisi aktif
        Row {
            Text("POSISI AKTIF", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("${s.positions.size} posisi · ${s.pendings.size} limit", color = Dim, fontSize = 11.sp)
        }
        if (s.positions.isEmpty() && s.pendings.isEmpty())
            Text("Tidak ada posisi", color = Dim, fontSize = 12.sp)
        s.positions.forEach { pos ->
            val usd = pnlUsd(pos.side, pos.lot, pos.entry, s.price)
            val rp = (usd * RATE).toLong()
            val pips = ((if (pos.side == Side.SELL) pos.entry - s.price else s.price - pos.entry) * 10).toInt()
            Panel(Modifier.fillMaxWidth(), border = pnlColor(rp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("XAUUSD", color = Color.White, fontWeight = FontWeight.ExtraBold)
                            Chip("${pos.side} MKT", if (pos.side == Side.SELL) Red else Green)
                            Chip("${f2(pos.lot)} lot", Amber)
                        }
                        Text("Entry ${f2(pos.entry)} · SL ${pos.sl?.let(::f2) ?: "--"} · TP ${pos.tp?.let(::f2) ?: "--"}", color = Dim, fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(idrS(rp), color = pnlColor(rp), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text("${if (pips >= 0) "+" else ""}${pips}p · ${if (usd >= 0) "+" else "-"}$${f2(abs(usd))}", color = Dim, fontSize = 10.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Btn("Tutup", Red) { vm.close(pos.id) }
                }
            }
        }
        s.pendings.forEach { pd ->
            Panel(Modifier.fillMaxWidth(), border = Amber.copy(alpha = 0.6f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("XAUUSD", color = Color.White, fontWeight = FontWeight.ExtraBold)
                            Chip("${pd.side} LIMIT", Amber)
                            Chip("${f2(pd.lot)} lot", Amber)
                        }
                        Text("Entry ${f2(pd.entry)} · SL ${pd.sl?.let(::f2) ?: "--"} · TP ${pd.tp?.let(::f2) ?: "--"}", color = Dim, fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("MENUNGGU", color = Amber, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text("${(abs(pd.entry - s.price) * 10).toInt()}p dari harga", color = Dim, fontSize = 10.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Btn("Batal", LineC) { vm.cancelPending(pd.id) }
                }
            }
        }

        // Saldo & margin
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("BALANCE", idr(s.balance), Blue, Modifier.weight(1f))
            Stat("FLOATING", idrS(fl), pnlColor(fl), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("MARGIN", idr(s.margin), Amber, Modifier.weight(1f))
            Stat("FREE MARGIN", idr(s.freeMargin), Green, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("TP", "${s.tp}", Green, Modifier.weight(1f))
            Stat("SL", "${s.sl}", Red, Modifier.weight(1f))
            Stat("WIN RATE", "${s.winRate}%", Amber, Modifier.weight(1f))
            Stat("NET PIPS", "${if (s.netPips >= 0) "+" else ""}${s.netPips}p", Green, Modifier.weight(1.3f))
        }

        // Sinyal
        Text("SINYAL", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.signals.forEach { sg ->
                val c = if (sg.side == Side.BUY) Green else Red
                Panel(Modifier.weight(1f), border = c.copy(alpha = 0.7f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("XAUUSD", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Spacer(Modifier.width(4.dp))
                        Chip(sg.status.name, when (sg.status) { SigStatus.VALID -> Green; SigStatus.EXPIRED -> Red; else -> Blue })
                    }
                    Text("${if (sg.side == Side.BUY) "▲" else "▼"} ${sg.side}   ${sg.time}", color = c, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Entry ${f2(sg.entry)}  SL ${f2(sg.sl)}", color = Color.White, fontSize = 11.sp)
                    Text("TP1 ${f2(sg.tp1)}  TP2 ${f2(sg.tp2)}", color = Color.White, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    Btn("⚡ One-Click", Amber, Modifier.fillMaxWidth(), enabled = sg.status == SigStatus.VALID) { vm.execSignal(sg.id) }
                }
            }
        }

        // Chart
        Chart(s.candles, s.price, s.positions)

        // Riwayat
        Text("RIWAYAT TRADE", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Panel(Modifier.fillMaxWidth()) {
            if (s.history.isEmpty()) Text("Belum ada trade tertutup", color = Dim, fontSize = 12.sp)
            s.history.take(8).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("${h.time} · ${h.side} ${f2(h.lot)}", color = Color.White, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${idrS(h.rp)} (${h.pips}p)", color = pnlColor(h.rp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Panel trade
        Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("LOT", color = Dim, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                Btn("−", LineC) { vm.changeLot(-0.01) }
                Text(f2(s.lot), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 12.dp))
                Btn("+", LineC) { vm.changeLot(0.01) }
                Spacer(Modifier.width(6.dp))
                Btn("+0.1", LineC) { vm.changeLot(0.10) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("BUY", Green, Modifier.weight(1f)) { vm.market(Side.BUY) }
                Btn("SELL", Red, Modifier.weight(1f)) { vm.market(Side.SELL) }
                Btn("Tutup Semua", LineC, Modifier.weight(1.2f), enabled = s.positions.isNotEmpty()) { vm.closeAll() }
            }
            Spacer(Modifier.height(8.dp))
            Btn("Reset Akun Demo", LineC, Modifier.fillMaxWidth()) { vm.resetAccount() }
        }
        Text("Harga emas dari gold-api.com (LIVE) atau simulasi (SIM) bila offline. Akun demo, tanpa uang sungguhan.", color = Dim, fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun Chart(candles: List<Candle>, price: Double, positions: List<Position>) {
    Canvas(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).background(CardC)) {
        val padR = 130f
        val w = size.width - padR
        val h = size.height
        val hi = candles.maxOf { it.h } + 0.6
        val lo = candles.minOf { it.l } - 0.6
        fun y(v: Double): Float = ((hi - v) / (hi - lo) * h).toFloat()
        val step = w / candles.size
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        val paint = Paint().apply { isAntiAlias = true; textSize = 26f }

        fun label(txt: String, yy: Float, col: Color) {
            paint.color = col.toArgb()
            drawIntoCanvas { it.nativeCanvas.drawText(txt, w + 8f, yy + 9f, paint) }
        }
        // grid & sumbu harga
        for (i in 0..4) {
            val v = lo + (hi - lo) * i / 4
            drawLine(LineC, Offset(0f, y(v)), Offset(w, y(v)), 1f)
            label(f2(v), y(v), Dim)
        }
        // support
        val s1 = candles.minOf { it.l }
        val s2 = candles.takeLast(max(2, candles.size / 2)).minOf { it.l }
        listOf(s1, s2).distinct().forEach {
            drawLine(Blue.copy(alpha = 0.6f), Offset(0f, y(it)), Offset(w, y(it)), 2f, pathEffect = dash)
            label("S ${f2(it)}", y(it) - 14f, Blue)
        }
        // candle
        candles.forEachIndexed { i, c ->
            val x = step * i + step / 2
            val col = if (c.c >= c.o) Green else Red
            drawLine(col, Offset(x, y(c.h)), Offset(x, y(c.l)), 2f)
            val top = y(max(c.o, c.c)); val bot = y(min(c.o, c.c))
            drawRect(col, Offset(x - step * 0.3f, top), Size(step * 0.6f, max(bot - top, 2f)))
        }
        // entry posisi
        positions.forEach {
            if (it.entry in lo..hi) {
                drawLine(Amber, Offset(0f, y(it.entry)), Offset(w, y(it.entry)), 2f, pathEffect = dash)
                label("${it.side} ${f2(it.entry)}", y(it.entry), Amber)
            }
        }
        // harga sekarang
        drawLine(Green, Offset(0f, y(price)), Offset(w, y(price)), 2f, pathEffect = dash)
        drawRect(Green, Offset(w, y(price) - 18f), Size(padR, 36f))
        paint.color = android.graphics.Color.BLACK
        paint.isFakeBoldText = true
        drawIntoCanvas { it.nativeCanvas.drawText(f2(price), w + 8f, y(price) + 9f, paint) }
    }
}
