package com.veritas.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

const val RATE = 18233.0   // USD -> IDR (simulasi)
const val LEV = 2000.0     // leverage 1:2000 (simulasi)
private const val GOLD_URL = "https://api.gold-api.com/price/XAU"

enum class Side { BUY, SELL }
enum class SigStatus { VALID, EXPIRED, EXECUTED }

data class Candle(val o: Double, val h: Double, val l: Double, val c: Double)
data class Position(val id: Int, val side: Side, val lot: Double, val entry: Double, val sl: Double?, val tp: Double?)
data class Pending(val id: Int, val side: Side, val lot: Double, val entry: Double, val sl: Double?, val tp: Double?)
data class Signal(
    val id: Int, val side: Side, val entry: Double, val sl: Double,
    val tp1: Double, val tp2: Double, val time: String, val status: SigStatus
)
data class Trade(val side: Side, val lot: Double, val entry: Double, val exit: Double, val rp: Long, val pips: Int, val time: String)

fun pnlUsd(side: Side, lot: Double, entry: Double, price: Double): Double =
    (if (side == Side.SELL) entry - price else price - entry) * lot * 100.0

data class UiState(
    val price: Double,
    val candles: List<Candle>,
    val positions: List<Position>,
    val pendings: List<Pending>,
    val signals: List<Signal>,
    val balance: Long,
    val realized: Long,
    val tp: Int,
    val sl: Int,
    val netPips: Int,
    val lot: Double,
    val history: List<Trade> = emptyList(),
    val live: Boolean = false,
    val msg: String? = null
) {
    val floating: Long get() = positions.sumOf { (pnlUsd(it.side, it.lot, it.entry, price) * RATE).roundToLong() }
    val margin: Long get() = positions.sumOf { (it.entry * 100.0 * it.lot * RATE / LEV).roundToLong() }
    val freeMargin: Long get() = balance + floating - margin
    val winRate: Int get() = if (tp + sl == 0) 0 else (tp * 100f / (tp + sl)).roundToInt()
    val pctBalance: Double get() = if (balance == 0L) 0.0 else floating * 100.0 / balance
    val floatingPips: Int
        get() = positions.sumOf { ((if (it.side == Side.SELL) it.entry - price else price - it.entry) * 10).roundToInt() }
    val floatingUsd: Double get() = positions.sumOf { pnlUsd(it.side, it.lot, it.entry, price) }
}

private fun r2(x: Double) = Math.round(x * 100.0) / 100.0

class TradingViewModel(app: Application) : AndroidViewModel(app) {
    private val rnd = Random(System.nanoTime())
    private var tickN = 0
    private var nextId = 100
    private val fmt = DateTimeFormatter.ofPattern("HH:mm")
    private val zone = ZoneId.of("Asia/Jakarta")
    private fun wib() = LocalTime.now(zone).format(fmt) + " WIB"
    private val prefs = app.getSharedPreferences("veritas", 0)

    @Volatile private var livePrice: Double? = null
    @Volatile private var liveAt = 0L

    private val _s = MutableStateFlow(load(fresh(3633.76)))
    val state: StateFlow<UiState> = _s.asStateFlow()

    init {
        viewModelScope.launch { while (true) { delay(1000); tick() } }
        viewModelScope.launch { while (true) { fetchLive(); delay(5000) } }
        viewModelScope.launch {
            _s.map { it.copy(price = 0.0, candles = emptyList(), signals = emptyList(), msg = null, live = false) }
                .distinctUntilChanged()
                .collect { save(_s.value) }
        }
    }

    // ---------- harga live (gold-api.com, tanpa API key) ----------
    private suspend fun fetchLive() = withContext(Dispatchers.IO) {
        try {
            val c = URL(GOLD_URL).openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 5000
            val body = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            val px = JSONObject(body).getDouble("price")
            if (px > 0) { livePrice = r2(px); liveAt = System.currentTimeMillis() }
        } catch (_: Exception) { /* offline -> pakai simulasi */ }
    }

    // ---------- state awal ----------
    private fun fresh(b: Double): UiState {
        val list = ArrayList<Candle>()
        var c = b
        repeat(32) {
            val o = r2(c - rnd.nextGaussian() * 1.6 + 0.3)
            val h = r2(max(o, c) + rnd.nextDouble() * 1.2)
            val l = r2(min(o, c) - rnd.nextDouble() * 1.2)
            list.add(0, Candle(o, h, l, c))
            c = o
        }
        return UiState(
            price = b,
            candles = list,
            positions = listOf(Position(1, Side.SELL, 1.69, r2(b + 44.10), null, null)),
            pendings = listOf(Pending(2, Side.SELL, 1.00, r2(b + 34.30), r2(b + 43.30), r2(b + 25.24))),
            signals = listOf(
                Signal(3, Side.BUY, r2(b - 0.92), r2(b - 9.92), r2(b + 8.08), r2(b + 17.08), wib(), SigStatus.VALID),
                Signal(4, Side.SELL, r2(b + 21.12), r2(b + 30.12), r2(b + 12.12), r2(b + 3.12), wib(), SigStatus.EXPIRED)
            ),
            balance = 705_257_910L, realized = 0L,
            tp = 66, sl = 9, netPips = 9680, lot = 0.10
        )
    }

    // ---------- simpan & muat ----------
    private fun jn(v: Double?): Any = v ?: JSONObject.NULL
    private fun save(s: UiState) {
        val o = JSONObject()
        o.put("balance", s.balance).put("realized", s.realized).put("tp", s.tp).put("sl", s.sl)
            .put("net", s.netPips).put("lot", s.lot).put("day", LocalDate.now(zone).toString())
        o.put("pos", JSONArray().also { a ->
            s.positions.forEach { a.put(JSONObject().put("id", it.id).put("side", it.side.name).put("lot", it.lot).put("entry", it.entry).put("sl", jn(it.sl)).put("tp", jn(it.tp))) }
        })
        o.put("pend", JSONArray().also { a ->
            s.pendings.forEach { a.put(JSONObject().put("id", it.id).put("side", it.side.name).put("lot", it.lot).put("entry", it.entry).put("sl", jn(it.sl)).put("tp", jn(it.tp))) }
        })
        o.put("hist", JSONArray().also { a ->
            s.history.forEach { a.put(JSONObject().put("side", it.side.name).put("lot", it.lot).put("entry", it.entry).put("exit", it.exit).put("rp", it.rp).put("pips", it.pips).put("time", it.time)) }
        })
        prefs.edit().putString("state", o.toString()).apply()
    }

    private fun load(base: UiState): UiState {
        val str = prefs.getString("state", null) ?: return base
        return try {
            val o = JSONObject(str)
            fun od(j: JSONObject, k: String): Double? = if (j.isNull(k)) null else j.getDouble(k)
            val pos = o.getJSONArray("pos").let { a ->
                (0 until a.length()).map { i -> val j = a.getJSONObject(i)
                    Position(j.getInt("id"), Side.valueOf(j.getString("side")), j.getDouble("lot"), j.getDouble("entry"), od(j, "sl"), od(j, "tp")) }
            }
            val pend = o.getJSONArray("pend").let { a ->
                (0 until a.length()).map { i -> val j = a.getJSONObject(i)
                    Pending(j.getInt("id"), Side.valueOf(j.getString("side")), j.getDouble("lot"), j.getDouble("entry"), od(j, "sl"), od(j, "tp")) }
            }
            val hist = o.getJSONArray("hist").let { a ->
                (0 until a.length()).map { i -> val j = a.getJSONObject(i)
                    Trade(Side.valueOf(j.getString("side")), j.getDouble("lot"), j.getDouble("entry"), j.getDouble("exit"), j.getLong("rp"), j.getInt("pips"), j.getString("time")) }
            }
            nextId = max(100, (pos.map { it.id } + pend.map { it.id }).maxOrNull()?.plus(1) ?: 100)
            val sameDay = o.optString("day") == LocalDate.now(zone).toString()
            // harga awal mengikuti entry posisi tersimpan agar floating wajar sebelum harga live tiba
            val ref = pos.firstOrNull()?.let { if (it.side == Side.SELL) it.entry - 44.10 else it.entry + 44.10 } ?: base.price
            base.copy(
                price = r2(ref), positions = pos, pendings = pend, history = hist,
                balance = o.getLong("balance"), realized = if (sameDay) o.getLong("realized") else 0L,
                tp = o.getInt("tp"), sl = o.getInt("sl"), netPips = o.getInt("net"), lot = o.getDouble("lot")
            )
        } catch (_: Exception) { base }
    }

    // ---------- logika trading ----------
    private fun closeIn(s: UiState, pos: Position, at: Double): UiState {
        val usd = pnlUsd(pos.side, pos.lot, pos.entry, at)
        val rp = (usd * RATE).roundToLong()
        val pips = ((if (pos.side == Side.SELL) pos.entry - at else at - pos.entry) * 10).roundToInt()
        val win = usd >= 0
        return s.copy(
            positions = s.positions - pos,
            balance = s.balance + rp,
            realized = s.realized + rp,
            tp = s.tp + if (win) 1 else 0,
            sl = s.sl + if (win) 0 else 1,
            netPips = s.netPips + pips,
            history = (listOf(Trade(pos.side, pos.lot, pos.entry, at, rp, pips, wib())) + s.history).take(50),
            msg = (if (win) "Profit " else "Loss ") + idr(rp)
        )
    }

    private fun openIn(s: UiState, side: Side, lot: Double, price: Double, sl: Double?, tp: Double?): UiState {
        val need = (price * 100.0 * lot * RATE / LEV).roundToLong()
        if (s.freeMargin < need) return s.copy(msg = "Margin tidak cukup")
        val pos = Position(nextId++, side, lot, price, sl, tp)
        return s.copy(positions = s.positions + pos, msg = "$side ${"%.2f".format(lot)} lot @ $price")
    }

    private fun tick() {
        tickN++
        var s = _s.value
        val lp = livePrice
        val isLive = lp != null && System.currentTimeMillis() - liveAt < 20_000
        val p = if (isLive) lp!! else r2(s.price + rnd.nextGaussian() * 0.45)
        val cs = s.candles.toMutableList()
        if (isLive && !s.live) {
            cs.clear(); cs.add(Candle(p, p, p, p))      // mulai chart dari harga nyata
        } else if (tickN % 6 == 0) {
            cs.add(Candle(p, p, p, p)); if (cs.size > 36) cs.removeAt(0)
        } else {
            val l = cs.last(); cs[cs.lastIndex] = l.copy(h = max(l.h, p), l = min(l.l, p), c = p)
        }
        s = s.copy(price = p, candles = cs, live = isLive)

        val trig = s.pendings.filter { if (it.side == Side.SELL) p >= it.entry else p <= it.entry }
        if (trig.isNotEmpty()) {
            s = s.copy(
                pendings = s.pendings - trig.toSet(),
                positions = s.positions + trig.map { Position(nextId++, it.side, it.lot, it.entry, it.sl, it.tp) },
                msg = "Limit order terisi"
            )
        }
        for (pos in s.positions) {
            val tpHit = pos.tp?.let { if (pos.side == Side.SELL) p <= it else p >= it } == true
            val slHit = pos.sl?.let { if (pos.side == Side.SELL) p >= it else p <= it } == true
            if (tpHit) s = closeIn(s, pos, pos.tp!!) else if (slHit) s = closeIn(s, pos, pos.sl!!)
        }
        if (tickN % 60 == 0) {
            val sigs = s.signals.map { if (it.status == SigStatus.VALID) it.copy(status = SigStatus.EXPIRED) else it }.toMutableList()
            val side = if (rnd.nextBoolean()) Side.BUY else Side.SELL
            val e = r2(p + if (side == Side.BUY) -0.9 else 0.9)
            val d = if (side == Side.BUY) 1 else -1
            sigs.add(0, Signal(nextId++, side, e, r2(e - 9 * d), r2(e + 8 * d), r2(e + 17 * d), wib(), SigStatus.VALID))
            s = s.copy(signals = sigs.take(2))
        }
        _s.value = s
    }

    fun clearMsg() { _s.value = _s.value.copy(msg = null) }
    fun changeLot(delta: Double) {
        _s.value = _s.value.copy(lot = r2((_s.value.lot + delta).coerceIn(0.01, 10.0)))
    }
    fun market(side: Side) { val s = _s.value; _s.value = openIn(s, side, s.lot, s.price, null, null) }
    fun close(id: Int) {
        val s = _s.value; val pos = s.positions.firstOrNull { it.id == id } ?: return
        _s.value = closeIn(s, pos, s.price)
    }
    fun closeAll() {
        var s = _s.value
        if (s.positions.isEmpty()) return
        for (pos in s.positions) s = closeIn(s, pos, s.price)
        _s.value = s.copy(msg = "Semua posisi ditutup")
    }
    fun cancelPending(id: Int) {
        _s.value = _s.value.copy(pendings = _s.value.pendings.filter { it.id != id }, msg = "Order dibatalkan")
    }
    fun execSignal(id: Int) {
        val s = _s.value
        val sg = s.signals.firstOrNull { it.id == id && it.status == SigStatus.VALID } ?: return
        val n = openIn(s, sg.side, s.lot, s.price, sg.sl, sg.tp1)
        _s.value = if (n.positions.size > s.positions.size)
            n.copy(signals = n.signals.map { if (it.id == id) it.copy(status = SigStatus.EXECUTED) else it })
        else n
    }
    /** Reset akun demo; posisi & sinyal contoh disusun ulang di sekitar harga saat ini. */
    fun resetAccount() {
        val s = _s.value
        nextId = 100
        _s.value = fresh(s.price).copy(live = s.live, msg = "Akun direset")
    }
}
