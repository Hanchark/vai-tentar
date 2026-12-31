package app.vaitentar

import android.graphics.Color

/** One Caixa lottery and its rules. Odds, prices and tiers follow the tables on loterias.caixa.gov.br (checked 26/11/2026). */
class Lottery(
    val id: String,
    val apiName: String,
    val name: String,
    val pool: Int,            // numbers on the ticket (1..pool)
    val drawn: Int,           // numbers drawn
    val minPick: Int,         // smallest bet
    val maxPick: Int,         // largest bet
    val basePriceCents: Long, // price of the simple bet (minPick numbers)
    val minHits: Int,         // lowest prize tier
    val color: Int,           // ball colour (white text must read on it)
    val tierNames: Map<Int, String>,   // hits -> tier name ("Quadra")
    val maxCotas: Map<Int, Int>,       // bolão: max cotas by bet size (Caixa table)
    val maxGames: Map<Int, Int>,       // bolão: max games per receipt by bet size
    val drawDays: String,
) {
    val tierCount get() = drawn - minHits + 1
    /** Hit counts that win a prize, best first (6,5,4 / 15..11 / 5..2). */
    val prizeHits: List<Int> get() = (drawn downTo minHits).toList()
    val evensInPool get() = pool / 2

    fun choose(n: Int, k: Int): Long {
        if (k < 0 || k > n) return 0
        var r = 1L
        val kk = minOf(k, n - k)
        for (i in 1..kk) r = r * (n - kk + i) / i
        return r
    }

    val totalCombinations: Long get() = choose(pool, drawn)

    /** Number of simple bets inside a bet of n numbers. */
    fun simpleBets(n: Int): Long = choose(n, drawn)
    fun costCents(n: Int): Long = basePriceCents * simpleBets(n)

    /** Ways the draw can hit exactly k of the n numbers of the bet. */
    fun waysExactly(n: Int, k: Int): Long = choose(n, k) * choose(pool - n, drawn - k)

    /** "1 in x": total / ways (Caixa publishes the same quantity). */
    fun oneIn(n: Int, k: Int): Double = totalCombinations.toDouble() / waysExactly(n, k).toDouble()
    fun probability(n: Int, k: Int): Double = waysExactly(n, k).toDouble() / totalCombinations.toDouble()

    fun evenProbability(k: Int): Double =
        choose(evensInPool, k).toDouble() * choose(pool - evensInPool, drawn - k).toDouble() / totalCombinations.toDouble()

    /** Exact number of combinations for each sum (index = sum). */
    val sumWays: LongArray by lazy {
        val maxSum = pool * (pool + 1) / 2
        val dp = Array(drawn + 1) { LongArray(maxSum + 1) }
        dp[0][0] = 1
        for (num in 1..pool) for (c in drawn - 1 downTo 0) for (s in maxSum - num downTo 0) {
            if (dp[c][s] != 0L) dp[c + 1][s + num] += dp[c][s]
        }
        dp[drawn]
    }

    fun tierName(hits: Int): String? = tierNames[hits]
    /** Tier index (0 = top prize) of a hit count, or -1 when it wins nothing. */
    fun tierIndex(hits: Int): Int = if (hits in minHits..drawn) drawn - hits else -1

    fun hitTitle(hits: Int): String {
        val t = tierName(hits)
        return when {
            t != null && t.endsWith("acertos") -> "Premiado! $hits acertos"
            t != null -> "$t! $hits acertos"
            hits == 0 -> "Nenhum acerto"
            hits == 1 -> "1 acerto, sem prêmio"
            else -> "$hits acertos, sem prêmio"
        }
    }

    /** "Sena", "Quina", "Quadra" / "15 acertos"... label of a tier for lists. */
    fun tierLabel(hits: Int): String = tierName(hits) ?: "$hits acertos"

    fun maxCotasFor(n: Int): Int = maxCotas[n] ?: 100
    fun maxGamesFor(n: Int): Int = maxGames[n] ?: 10

    companion object {
        const val PRICE_CHECKED_ON = "26/11/2026"
    }
}

object Lotteries {
    val MEGA = Lottery(
        "megasena", "megasena", "Mega-Sena", 60, 6, 6, 20, 600, 4, Color.parseColor("#006B3C"),
        mapOf(6 to "Sena", 5 to "Quina", 4 to "Quadra"),
        (6..20).zip(listOf(8, 50, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100)).toMap(),
        (6..20).zip(listOf(10, 10, 10, 10, 10, 10, 10, 10, 10, 7, 4, 3, 2, 1, 1)).toMap(),
        "terças, quintas e sábados, cerca de 20h",
    )
    val LOTOFACIL = Lottery(
        "lotofacil", "lotofacil", "Lotofácil", 25, 15, 15, 20, 350, 11, Color.parseColor("#8E1B8E"),
        mapOf(15 to "15 acertos", 14 to "14 acertos", 13 to "13 acertos", 12 to "12 acertos", 11 to "11 acertos"),
        mapOf(15 to 7, 16 to 35, 17 to 40, 18 to 50, 19 to 85, 20 to 100),
        mapOf(15 to 10, 16 to 10, 17 to 10, 18 to 10, 19 to 9, 20 to 4),
        "de segunda a sábado, cerca de 20h",
    )
    val QUINA = Lottery(
        "quina", "quina", "Quina", 80, 5, 5, 15, 300, 2, Color.parseColor("#2B3FA8"),
        mapOf(5 to "Quina", 4 to "Quadra", 3 to "Terno", 2 to "Duque"),
        mapOf(5 to 7, 6 to 25, 7 to 50, 8 to 50, 9 to 50, 10 to 50, 11 to 50, 12 to 50, 13 to 50, 14 to 50, 15 to 50),
        (5..15).associateWith { 10 },
        "de segunda a sexta a partir das 21h e aos domingos a partir das 11h",
    )
    val all = listOf(MEGA, LOTOFACIL, QUINA)
    fun byId(id: String?): Lottery = all.firstOrNull { it.id == id } ?: MEGA

    @Volatile var current: Lottery = MEGA
}
