package app.vaitentar

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class Draw(
    val number: Int,
    val date: String,          // dd/MM/yyyy
    val nums: IntArray,        // drawn numbers, ascending
    val winners: IntArray,     // per prize tier, best first
    val prizes: DoubleArray,   // prize per winning bet, per tier
) {
    val dateKey: Int get() = dateKey(date)
    val sum: Int get() = nums.sum()
    val evens: Int get() = nums.count { it % 2 == 0 }
    fun winnersOf(tier: Int) = if (tier in winners.indices) winners[tier] else 0
    fun prizeOf(tier: Int) = if (tier in prizes.indices) prizes[tier] else 0.0
    fun has(n: Int) = java.util.Arrays.binarySearch(nums, n) >= 0

    fun toCsv(): String {
        val sb = StringBuilder()
        sb.append(number).append(';').append(date).append(';').append(nums.joinToString(","))
        for (i in winners.indices) sb.append(';').append(winners[i]).append(';').append(prizes[i])
        return sb.toString()
    }

    companion object {
        fun dateKey(d: String): Int {
            val p = d.split("/")
            return if (p.size == 3) p[2].toInt() * 10000 + p[1].toInt() * 100 + p[0].toInt() else 0
        }

        /** n;date;a,b,c..;winners;prize;winners;prize... (tiers best first) */
        fun fromCsv(line: String, lot: Lottery): Draw? = try {
            val f = line.trim().split(";")
            val nums = f[2].split(",").map { it.toInt() }.sorted().toIntArray()
            if (nums.size != lot.drawn) null else {
                val w = IntArray(lot.tierCount); val p = DoubleArray(lot.tierCount)
                for (i in 0 until lot.tierCount) {
                    if (3 + 2 * i + 1 < f.size) { w[i] = f[3 + 2 * i].toInt(); p[i] = f[4 + 2 * i].toDouble() }
                }
                Draw(f[0].toInt(), f[1], nums, w, p)
            }
        } catch (e: Exception) { null }

        /** Parses one JSON answer of the Caixa API (/{lottery} or /{lottery}/{n}). */
        fun fromApi(j: JSONObject, lot: Lottery): Draw? = try {
            val arr = j.getJSONArray("listaDezenas")
            val nums = (0 until arr.length()).map { arr.getString(it).trim().toInt() }.sorted().toIntArray()
            if (nums.size != lot.drawn) null else {
                val w = IntArray(lot.tierCount); val pz = DoubleArray(lot.tierCount)
                val r = j.optJSONArray("listaRateioPremio")
                if (r != null) for (i in 0 until r.length()) {
                    val o = r.getJSONObject(i)
                    val faixa = o.optInt("faixa")
                    if (faixa in 1..lot.tierCount) { w[faixa - 1] = o.optInt("numeroDeGanhadores"); pz[faixa - 1] = o.optDouble("valorPremio", 0.0) }
                }
                Draw(j.getInt("numero"), j.getString("dataApuracao"), nums, w, pz)
            }
        } catch (e: Exception) { null }
    }
}

/** What the API tells us about the next draw (only known for the latest result). */
class NextInfo(val date: String, val estimate: Double, val accumulated: Boolean, val number: Int, val place: String)

/** History of one lottery: bundled snapshot + local cache, updated from the official Caixa API. */
class LotteryData(val lot: Lottery) {
    @Volatile var draws: List<Draw> = emptyList(); private set
    @Volatile var next: NextInfo? = null; private set
    @Volatile var lastUpdatedMs: Long = 0L; private set
    @Volatile var snapshotDate: String = DrawStore.SNAPSHOT_DATE; private set

    private fun asset() = "${lot.id}.csv"
    private fun cacheFile(c: Context) = File(c.filesDir, if (lot.id == "megasena") "megasena-cache.csv" else "${lot.id}-cache.csv")
    private fun prefs(c: Context) = c.getSharedPreferences("vt_data", Context.MODE_PRIVATE)
    private fun key(k: String) = if (lot.id == "megasena") k else "${lot.id}_$k"

    fun parseCsv(text: String): List<Draw> = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { Draw.fromCsv(it, lot) }.toList()

    fun load(c: Context) {
        val byNumber = HashMap<Int, Draw>()
        val asset = c.assets.open(asset()).bufferedReader().use { it.readText() }
        parseCsv(asset).forEach { byNumber[it.number] = it }
        val cf = cacheFile(c)
        if (cf.exists()) parseCsv(cf.readText()).forEach { byNumber[it.number] = it }
        draws = byNumber.values.sortedBy { it.number }
        val p = prefs(c)
        lastUpdatedMs = p.getLong(key("updated"), 0L)
        val nd = p.getString(key("next_date"), null)
        if (nd != null) {
            next = NextInfo(nd, p.getString(key("next_est"), null)?.toDoubleOrNull() ?: 0.0, p.getBoolean(key("next_acc"), true), p.getInt(key("next_num"), 0), p.getString(key("next_place"), "") ?: "")
        } else {
            runCatching {
                val j = JSONObject(c.assets.open("${lot.id}-next.json").bufferedReader().use { it.readText() })
                next = NextInfo(j.getString("date"), j.getDouble("estimate"), j.getBoolean("accumulated"), j.getInt("number"), j.getString("place"))
                snapshotDate = j.optString("snapshot", snapshotDate)
            }
        }
    }

    val latest: Draw? get() = draws.lastOrNull()
    fun byNumber(n: Int): Draw? = draws.firstOrNull { it.number == n }

    private fun get(url: String): JSONObject {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 15000; con.readTimeout = 20000
            con.setRequestProperty("User-Agent", DrawStore.UA)
            con.setRequestProperty("Accept", "application/json")
            con.setRequestProperty("Referer", "https://loterias.caixa.gov.br/")
            con.setRequestProperty("Origin", "https://loterias.caixa.gov.br")
            val code = con.responseCode
            if (code != 200) throw java.io.IOException("HTTP $code")
            return JSONObject(con.inputStream.bufferedReader().use { it.readText() })
        } finally { con.disconnect() }
    }

    /** Downloads the latest result and any missing ones. Blocking: call off the main thread. Returns how many draws are new. */
    @Synchronized
    fun update(c: Context): Result<Int> = runCatching {
        val api = "https://servicebus2.caixa.gov.br/portaldeloterias/api/${lot.apiName}"
        val latestJson = get(api)
        val latestDraw = Draw.fromApi(latestJson, lot) ?: throw java.io.IOException("resposta inesperada")
        val have = draws.associateBy { it.number }.toMutableMap()
        val maxHave = have.keys.maxOrNull() ?: 0
        var added = 0
        if (latestDraw.number > maxHave) {
            if (latestDraw.number - maxHave > 500) throw java.io.IOException("muitos concursos atrasados")
            for (n in (maxHave + 1) until latestDraw.number) {
                val d = Draw.fromApi(get("$api/$n"), lot) ?: throw java.io.IOException("concurso $n inválido")
                have[n] = d; added++
            }
        }
        if (!have.containsKey(latestDraw.number)) added++
        have[latestDraw.number] = latestDraw
        val list = have.values.sortedBy { it.number }
        val tmp = File(c.filesDir, "${lot.id}-cache.tmp")
        tmp.writeText(list.joinToString("\n") { it.toCsv() } + "\n")
        tmp.renameTo(cacheFile(c)).also { if (!it) { cacheFile(c).delete(); tmp.renameTo(cacheFile(c)) } }
        val now = System.currentTimeMillis()
        val nxt = NextInfo(
            latestJson.optString("dataProximoConcurso"),
            latestJson.optDouble("valorEstimadoProximoConcurso", 0.0),
            latestJson.optBoolean("acumulado", true),
            latestJson.optInt("numeroConcursoProximo", latestDraw.number + 1),
            (latestJson.optString("localSorteio") + " em " + latestJson.optString("nomeMunicipioUFSorteio")).trim(),
        )
        prefs(c).edit().putLong(key("updated"), now).putString(key("next_date"), nxt.date).putString(key("next_est"), nxt.estimate.toString())
            .putBoolean(key("next_acc"), nxt.accumulated).putInt(key("next_num"), nxt.number).putString(key("next_place"), nxt.place).apply()
        draws = list; next = nxt; lastUpdatedMs = now
        added
    }
}

object DrawStore {
    const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    /** Date the bundled snapshots were downloaded from the Caixa API. */
    const val SNAPSHOT_DATE = "26/11/2026"
    private val map = Lotteries.all.associateWith { LotteryData(it) }
    @Volatile private var loaded = false

    @Synchronized fun load(c: Context) {
        if (loaded) return
        map.values.forEach { it.load(c) }
        loaded = true
    }

    fun of(lot: Lottery): LotteryData = map.getValue(lot)
    val cur: LotteryData get() = of(Lotteries.current)
}
