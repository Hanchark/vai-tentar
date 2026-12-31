package app.vaitentar

import org.junit.Assert.*
import org.junit.Test

/** Odds and prices against the tables Caixa publishes on loterias.caixa.gov.br (copied on 26/11/2026). */
class OddsTest {
    private val mega = Lotteries.MEGA
    private val loto = Lotteries.LOTOFACIL
    private val quina = Lotteries.QUINA

    @Test fun sena6() = assertEquals(50_063_860L, Math.round(mega.oneIn(6, 6)))

    /** Mega-Sena: n, sena, quina, quadra: exact match (nearest integer). */
    @Test fun megaMatchesCaixaTable() {
        val t = arrayOf(
            longArrayOf(6, 50063860, 154518, 2332), longArrayOf(7, 7151980, 44981, 1038), longArrayOf(8, 1787995, 17192, 539),
            longArrayOf(9, 595998, 7791, 312), longArrayOf(10, 238399, 3973, 195), longArrayOf(11, 108363, 2211, 129),
            longArrayOf(12, 54182, 1317, 90), longArrayOf(13, 29175, 828, 65), longArrayOf(14, 16671, 544, 48),
            longArrayOf(15, 10003, 370, 37), longArrayOf(16, 6252, 260, 29), longArrayOf(17, 4045, 188, 23),
            longArrayOf(18, 2697, 139, 19), longArrayOf(19, 1845, 105, 16), longArrayOf(20, 1292, 81, 13),
        )
        for (r in t) {
            val n = r[0].toInt()
            assertEquals("sena $n", r[1], Math.round(mega.oneIn(n, 6)))
            assertEquals("quina $n", r[2], Math.round(mega.oneIn(n, 5)))
            assertEquals("quadra $n", r[3], Math.round(mega.oneIn(n, 4)))
        }
    }

    /** Lotofácil, columns = 15..20 numbers; rows = 15,14,13,12,11 hits. Caixa rounds inconsistently, so allow 1.0. */
    @Test fun lotofacilMatchesCaixaTable() {
        val rows = mapOf(
            15 to doubleArrayOf(3268760.0, 204298.0, 24035.0, 4006.0, 843.0, 211.0),
            14 to doubleArrayOf(21792.0, 3027.0, 601.0, 153.0, 47.0, 17.0),
            13 to doubleArrayOf(692.0, 162.0, 49.0, 18.0, 8.0, 4.2),
            12 to doubleArrayOf(60.0, 21.0, 9.0, 5.0, 3.2, 2.6),
            11 to doubleArrayOf(11.0, 6.0, 4.0, 3.0, 2.9, 3.9),
        )
        for ((hits, vals) in rows) for ((i, v) in vals.withIndex()) {
            val n = 15 + i
            assertEquals("lotofacil $hits hits with $n", v, loto.oneIn(n, hits), 1.0)
        }
    }

    /** Quina: n, quina, quadra, terno, duque. */
    @Test fun quinaMatchesCaixaTable() {
        val t = arrayOf(
            doubleArrayOf(5.0, 24040016.0, 64106.0, 866.0, 36.0), doubleArrayOf(6.0, 4006669.0, 21658.0, 445.0, 25.0),
            doubleArrayOf(7.0, 1144763.0, 9409.0, 261.0, 18.0), doubleArrayOf(8.0, 429286.0, 4770.0, 168.0, 14.0),
            doubleArrayOf(9.0, 190794.0, 2687.0, 115.0, 12.0), doubleArrayOf(10.0, 95396.0, 1635.0, 82.0, 9.0),
            doubleArrayOf(11.0, 52035.0, 1056.0, 62.0, 8.0), doubleArrayOf(12.0, 30354.0, 714.0, 48.0, 7.0),
            doubleArrayOf(13.0, 18679.0, 502.0, 38.0, 6.0), doubleArrayOf(14.0, 12008.0, 364.0, 31.0, 5.8),
            doubleArrayOf(15.0, 8005.0, 271.0, 25.0, 5.2),
        )
        for (r in t) {
            val n = r[0].toInt()
            for ((i, hits) in listOf(5, 4, 3, 2).withIndex()) assertEquals("quina $hits hits with $n", r[i + 1], quina.oneIn(n, hits), 1.0)
        }
    }

    @Test fun totals() {
        assertEquals(50_063_860L, mega.totalCombinations)
        assertEquals(3_268_760L, loto.totalCombinations)
        assertEquals(24_040_016L, quina.totalCombinations)
    }

    @Test fun pricesMatchCaixaTables() {
        assertEquals(600L, mega.costCents(6)); assertEquals(4_200L, mega.costCents(7)); assertEquals(126_000L, mega.costCents(10)); assertEquals(23_256_000L, mega.costCents(20))
        val lf = longArrayOf(350, 5_600, 47_600, 285_600, 1_356_600, 5_426_400)
        for (i in lf.indices) assertEquals("lotofacil ${15 + i}", lf[i], loto.costCents(15 + i))
        val q = longArrayOf(300, 1_800, 6_300, 16_800, 37_800, 75_600, 138_600, 237_600, 386_100, 600_600, 900_900)
        for (i in q.indices) assertEquals("quina ${5 + i}", q[i], quina.costCents(5 + i))
    }

    @Test fun probabilitiesSumToOne() {
        for (l in Lotteries.all) for (n in l.minPick..l.maxPick) {
            val s = (0..l.drawn).sumOf { k -> l.waysExactly(n, k) }
            assertEquals("${l.id} $n", l.totalCombinations, s)
        }
    }

    @Test fun sumWaysAndEvens() {
        for (l in Lotteries.all) {
            assertEquals(l.totalCombinations, l.sumWays.sum())
            assertEquals(1.0, (0..l.drawn).sumOf { l.evenProbability(it) }, 1e-9)
        }
    }

    @Test fun tiersAndTitles() {
        assertEquals(listOf(6, 5, 4), mega.prizeHits)
        assertEquals(listOf(15, 14, 13, 12, 11), loto.prizeHits)
        assertEquals(listOf(5, 4, 3, 2), quina.prizeHits)
        assertEquals(0, mega.tierIndex(6)); assertEquals(2, mega.tierIndex(4)); assertEquals(-1, mega.tierIndex(3))
        assertEquals(4, loto.tierIndex(11)); assertEquals(-1, loto.tierIndex(10))
        assertEquals(3, quina.tierIndex(2)); assertEquals(-1, quina.tierIndex(1))
        assertEquals("Quadra! 4 acertos", mega.hitTitle(4))
        assertEquals("Premiado! 14 acertos", loto.hitTitle(14))
        assertEquals("Duque! 2 acertos", quina.hitTitle(2))
        assertEquals("Nenhum acerto", quina.hitTitle(0))
    }

    @Test fun bolaoLimitsFollowCaixaTables() {
        assertEquals(8, mega.maxCotasFor(6)); assertEquals(50, mega.maxCotasFor(7)); assertEquals(100, mega.maxCotasFor(20))
        assertEquals(7, loto.maxCotasFor(15)); assertEquals(100, loto.maxCotasFor(20))
        assertEquals(7, quina.maxCotasFor(5)); assertEquals(50, quina.maxCotasFor(15))
    }
}
