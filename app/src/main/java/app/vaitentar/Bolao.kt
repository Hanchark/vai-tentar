package app.vaitentar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

class Person(val name: String, val shares: Int)

/** A bolão (group bet) saved by the user. Money is always in cents. */
class Bolao(
    val id: Long,
    val name: String,
    val lottery: Lottery,
    val games: Int,
    val picks: Int,
    val feePct: Int,                 // service fee charged by the lottery shop, 0..35 (% of each cota)
    val people: List<Person>,
    val prizeCents: Long,            // reference prize typed / chosen (0 = none yet)
    val prizeIsNet: Boolean,         // true: the value already has income tax withheld
    val taxPerCota: Boolean,         // tax threshold applied to each person's part instead of the whole ticket
) {
    val totalShares get() = people.sumOf { it.shares }
    val totalCostCents get() = games * lottery.costCents(picks)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("lottery", lottery.id).put("games", games).put("picks", picks)
        .put("feePct", feePct).put("prizeCents", prizeCents).put("prizeIsNet", prizeIsNet).put("taxPerCota", taxPerCota)
        .put("people", JSONArray().also { a -> people.forEach { a.put(JSONObject().put("name", it.name).put("shares", it.shares)) } })

    companion object {
        fun fromJson(o: JSONObject): Bolao? = try {
            val lot = Lotteries.byId(o.getString("lottery"))
            val ps = o.getJSONArray("people")
            val people = (0 until ps.length()).map { Person(ps.getJSONObject(it).getString("name"), ps.getJSONObject(it).getInt("shares").coerceIn(1, 999)) }
            val picks = o.getInt("picks")
            val games = o.getInt("games")
            if (people.size !in 1..60 || picks !in lot.minPick..lot.maxPick || games !in 1..50) null
            else Bolao(o.getLong("id"), o.optString("name", "Bolão"), lot, games, picks, o.optInt("feePct", 0).coerceIn(0, 35), people,
                o.optLong("prizeCents", 0L).coerceAtLeast(0), o.optBoolean("prizeIsNet", false), o.optBoolean("taxPerCota", false))
        } catch (e: Exception) { null }
    }
}

class PersonShare(val person: Person, val payCents: Long, val feeCents: Long, val grossCents: Long, val taxCents: Long, val netCents: Long)

class BolaoResult(val shares: List<PersonShare>, val totalCostCents: Long, val totalFeeCents: Long, val prizeGrossCents: Long, val totalTaxCents: Long, val prizeNetCents: Long)

object BolaoCalc {
    /** "1.500,50", "1500,5", "1500.50", "R$ 2 000" → cents. Null when it is not a valid non-negative amount. */
    fun parseMoneyCents(raw: String): Long? {
        var s = raw.trim().replace("R$", "").replace(" ", "").replace("\u00a0", "")
        if (s.isEmpty()) return null
        s = if (',' in s) s.replace(".", "").replace(',', '.')
        else if (s.count { it == '.' } > 1 || Regex("\\.\\d{3}$").containsMatchIn(s)) s.replace(".", "") else s
        return try {
            val v = java.math.BigDecimal(s).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP)
            if (v.signum() < 0 || v > java.math.BigDecimal("100000000000000")) null else v.toLong()
        } catch (e: NumberFormatException) { null }
    }

    /** Income tax on lottery prizes: 30% of the part that exceeds the first bracket of the monthly IRPF table.
     *  Receita Federal, "Tributação de 2026" (first bracket up to R$ 2.428,80; prizes in cash 30%), checked 26/11/2026. */
    const val IR_RATE_PERCENT = 30
    const val IR_THRESHOLD_CENTS = 242_880L
    const val IR_CHECKED_ON = "26/11/2026"

    fun irCents(grossCents: Long): Long {
        val over = grossCents - IR_THRESHOLD_CENTS
        if (over <= 0) return 0
        return BigDecimal(over).multiply(BigDecimal(IR_RATE_PERCENT)).divide(BigDecimal(100), 0, RoundingMode.HALF_UP).toLong()
    }

    /** Splits `total` cents in proportion to `weights` so that the parts add up exactly (largest remainder). */
    fun allocate(total: Long, weights: List<Int>): List<Long> {
        val sum = weights.sum().toLong()
        if (sum <= 0 || weights.isEmpty()) return weights.map { 0L }
        val base = weights.map { total * it / sum }
        var left = total - base.sum()
        val order = weights.indices.sortedByDescending { (total * weights[it]) % sum }
        val out = base.toMutableList()
        var i = 0
        while (left > 0) { out[order[i % order.size]]++; left--; i++ }
        return out
    }

    fun feeOf(payCents: Long, feePct: Int): Long = BigDecimal(payCents).multiply(BigDecimal(feePct)).divide(BigDecimal(100), 0, RoundingMode.HALF_UP).toLong()

    fun compute(b: Bolao): BolaoResult {
        val w = b.people.map { it.shares }
        val pay = allocate(b.totalCostCents, w)
        val fee = pay.map { feeOf(it, b.feePct) }
        val prize = b.prizeCents
        val gross: List<Long>; val tax: List<Long>; val net: List<Long>
        if (b.prizeIsNet) {
            // value already net of income tax: just split it
            net = allocate(prize, w); gross = net; tax = w.map { 0L }
        } else if (b.taxPerCota) {
            gross = allocate(prize, w)
            tax = gross.map { irCents(it) }
            net = gross.indices.map { gross[it] - tax[it] }
        } else {
            val t = irCents(prize)
            gross = allocate(prize, w)
            val netTotal = prize - t
            net = allocate(netTotal, w)
            tax = gross.indices.map { gross[it] - net[it] }
        }
        val shares = b.people.indices.map { PersonShare(b.people[it], pay[it], fee[it], gross[it], tax[it], net[it]) }
        return BolaoResult(shares, b.totalCostCents, fee.sum(), if (b.prizeIsNet) 0 else prize, tax.sum(), net.sum())
    }
}

object Boloes {
    private fun prefs(c: Context) = c.getSharedPreferences("vt_boloes", Context.MODE_PRIVATE)
    fun parse(json: String): List<Bolao> {
        val arr = try { JSONArray(json) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { Bolao.fromJson(arr.getJSONObject(it)) }
    }
    fun toJson(list: List<Bolao>) = JSONArray().also { a -> list.forEach { a.put(it.toJson()) } }
    fun all(c: Context): List<Bolao> = parse(prefs(c).getString("boloes", "[]") ?: "[]")
    fun replaceAll(c: Context, l: List<Bolao>) { prefs(c).edit().putString("boloes", toJson(l).toString()).apply() }
    fun save(c: Context, b: Bolao) { replaceAll(c, all(c).filter { it.id != b.id } + b) }
    fun remove(c: Context, id: Long) = replaceAll(c, all(c).filter { it.id != id })
}
