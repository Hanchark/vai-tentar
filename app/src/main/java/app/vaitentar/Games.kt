package app.vaitentar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

class SavedGame(val id: Long, val lottery: Lottery, val nums: IntArray)

class GameResult(val lot: Lottery, val hits: IntArray) {
    val count get() = hits.size
    val wins get() = lot.tierIndex(count) >= 0
    val title: String get() = lot.hitTitle(count)
    /** "Quadra", "Terno"... or null when nothing is won. */
    val tier: String? get() = lot.tierName(count)
}

object Games {
    private fun prefs(c: Context) = c.getSharedPreferences("vt_games", Context.MODE_PRIVATE)

    /** Games of 1.0 had no lottery field: they are Mega-Sena games. */
    fun parse(json: String): List<SavedGame> {
        val arr = try { JSONArray(json) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull {
            try {
                val o = arr.getJSONObject(it)
                val lot = Lotteries.byId(o.optString("l", "megasena"))
                val ns = o.getJSONArray("n")
                val nums = (0 until ns.length()).map { i -> ns.getInt(i) }.distinct().sorted().toIntArray()
                if (nums.size in lot.minPick..lot.maxPick && nums.all { n -> n in 1..lot.pool }) SavedGame(o.getLong("id"), lot, nums) else null
            } catch (e: Exception) { null }
        }
    }

    fun toJson(games: List<SavedGame>): JSONArray {
        val arr = JSONArray()
        games.forEach { g -> arr.put(JSONObject().put("id", g.id).put("l", g.lottery.id).put("n", JSONArray(g.nums.toList()))) }
        return arr
    }

    fun all(c: Context): List<SavedGame> = parse(prefs(c).getString("games", "[]") ?: "[]")
    fun list(c: Context, lot: Lottery): List<SavedGame> = all(c).filter { it.lottery == lot }
    fun replaceAll(c: Context, games: List<SavedGame>) { prefs(c).edit().putString("games", toJson(games).toString()).apply() }

    private var lastId = 0L
    @Synchronized private fun newId(): Long { val t = System.currentTimeMillis(); lastId = if (t > lastId) t else lastId + 1; return lastId }

    fun add(c: Context, lot: Lottery, nums: IntArray): SavedGame {
        val g = SavedGame(newId(), lot, nums.sorted().toIntArray())
        replaceAll(c, all(c) + g)
        return g
    }

    /** Saves many games at once (fechamentos); returns how many were added. */
    fun addAll(c: Context, lot: Lottery, list: List<IntArray>): Int {
        val added = list.map { SavedGame(newId(), lot, it.sorted().toIntArray()) }
        replaceAll(c, all(c) + added)
        return added.size
    }

    fun remove(c: Context, id: Long) = replaceAll(c, all(c).filter { it.id != id })

    fun check(g: SavedGame, d: Draw): GameResult = GameResult(g.lottery, g.nums.filter { d.has(it) }.toIntArray())

    /** In how many past draws would this game have hit k numbers? (index = hits) */
    fun history(g: SavedGame, draws: List<Draw>): IntArray {
        val r = IntArray(g.lottery.drawn + 1)
        for (d in draws) { var h = 0; for (n in g.nums) if (d.has(n)) h++; if (h < r.size) r[h]++ }
        return r
    }
}

class GenFilters(val avoidSequences: Boolean, val balanceEvenOdd: Boolean, val noPastWinner: Boolean)

object Generator {
    private val rnd = SecureRandom()

    /** Longest run of consecutive numbers allowed is runLimit-1 when the filter is on. */
    fun runLimit(lot: Lottery) = if (lot.id == "lotofacil") 5 else 3

    fun hasRun(nums: IntArray, len: Int): Boolean {
        val s = nums.sorted()
        var run = 1
        for (i in 1 until s.size) {
            run = if (s[i] == s[i - 1] + 1) run + 1 else 1
            if (run >= len) return true
        }
        return false
    }

    fun balanced(lot: Lottery, nums: IntArray): Boolean {
        val evens = nums.count { it % 2 == 0 }
        val expected = nums.size * lot.evensInPool.toDouble() / lot.pool
        return kotlin.math.abs(evens - expected) <= 1.0
    }

    /** True if every number of some past draw is inside this game (i.e. it would already have won the top prize). */
    fun isPastWinner(nums: IntArray, draws: List<Draw>): Boolean {
        val set = nums.toHashSet()
        return draws.any { d -> d.nums.all { it in set } }
    }

    fun one(lot: Lottery, count: Int, f: GenFilters, draws: List<Draw>): IntArray? {
        repeat(30000) {
            val pool = (1..lot.pool).toMutableList()
            val pick = IntArray(count) { pool.removeAt(rnd.nextInt(pool.size)) }.sortedArray()
            if (f.avoidSequences && hasRun(pick, runLimit(lot))) return@repeat
            if (f.balanceEvenOdd && !balanced(lot, pick)) return@repeat
            if (f.noPastWinner && isPastWinner(pick, draws)) return@repeat
            return pick
        }
        return null
    }

    fun many(lot: Lottery, games: Int, count: Int, f: GenFilters, draws: List<Draw>): List<IntArray> {
        val out = ArrayList<IntArray>()
        var guard = 0
        while (out.size < games && guard++ < games * 20) {
            val g = one(lot, count, f, draws) ?: break
            if (out.none { it.contentEquals(g) }) out.add(g)
        }
        return out
    }
}
