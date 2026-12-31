package app.vaitentar

import kotlin.math.expm1
import kotlin.math.ln1p

/** Cost x chance comparison of ways to spend money on one lottery. Exact combinatorics, prices from [Lottery]. */
object Compare {
    /** One prize tier of a row. `oneIn` = 1 in x; `times` = chance divided by the chance of a simple game; costPerChanceCents = cost / times. */
    class Tier(val hits: Int, val oneIn: Double, val times: Double, val costPerChanceCents: Double)

    class Row(val label: String, val costCents: Long, val simpleGames: Long, val tiers: List<Tier>, val approx: Boolean, val note: String)

    private fun simpleP(lot: Lottery, hits: Int) = lot.probability(lot.drawn, hits)

    private fun build(lot: Lottery, label: String, cost: Long, games: Long, probs: (Int) -> Double, approx: Boolean, note: String): Row {
        val tiers = lot.prizeHits.map { h ->
            val p = probs(h)
            val times = p / simpleP(lot, h)
            Tier(h, 1.0 / p, times, cost / times)
        }
        return Row(label, cost, games, tiers, approx, note)
    }

    fun single(lot: Lottery): Row = build(lot, "1 jogo simples", lot.basePriceCents, 1, { simpleP(lot, it) }, false, "")

    /** One bet of n numbers (chance = the draw has exactly k of your n numbers: the same convention as the Caixa tables). */
    fun bet(lot: Lottery, n: Int): Row = build(lot, "1 aposta de $n números", lot.costCents(n), lot.simpleBets(n), { lot.probability(n, it) }, false, "")

    /** `games` different simple games. Top prize: exactly games/total. Smaller prizes: at least one game with exactly k hits, as if the games were independent (close, not exact). */
    fun simpleGames(lot: Lottery, games: Long, label: String = "$games jogos simples"): Row {
        val total = lot.totalCombinations.toDouble()
        return build(lot, label, lot.basePriceCents * games, games, { h ->
            val p = simpleP(lot, h)
            if (h == lot.drawn) minOf(1.0, games / total) else -expm1(games * ln1p(-p))
        }, true, "")
    }

    /** Your share of a bolão with `cotas` equal cotas on a bet of n numbers: same draw chance, but you take 1/cotas of any prize. Without the lottery shop's fee. */
    fun cota(lot: Lottery, n: Int, cotas: Int): Row {
        val cost = (lot.costCents(n) + cotas - 1) / cotas
        return build(lot, "1 cota de bolão (1 de $cotas)", cost, lot.simpleBets(n), { lot.probability(n, it) / cotas }, false, "")
    }

    /** How many cotas the comparison uses for a bet of n numbers. */
    fun cotasFor(lot: Lottery, n: Int): Int = minOf(10, lot.maxCotasFor(n))

    /** Formats "7,0×", "0,70×", "1.234×". */
    fun timesText(x: Double): String = when {
        x >= 100 -> Ui.int(Math.round(x)) + "×"
        x >= 10 -> String.format(Ui.ptBR, "%.1f", x) + "×"
        x >= 1 -> String.format(Ui.ptBR, "%.1f", x) + "×"
        else -> String.format(Ui.ptBR, "%.2f", x) + "×"
    }
}
