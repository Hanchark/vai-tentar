package app.vaitentar

import org.junit.Assert.*
import org.junit.Test

class CompareTest {
    private val mega = Lotteries.MEGA

    @Test fun singleGame() {
        val r = Compare.single(mega)
        assertEquals(600L, r.costCents)
        assertEquals(50_063_860L, Math.round(r.tiers[0].oneIn))
        assertEquals(1.0, r.tiers[0].times, 1e-12)
    }

    /** Top prize: doubling the money doubles the chance exactly, so the cost per chance is always the price of one game. */
    @Test fun costPerChanceOfSenaIsConstant() {
        for (lot in Lotteries.all) for (n in lot.minPick..lot.maxPick) {
            val r = Compare.bet(lot, n)
            assertEquals("${lot.id} $n", lot.basePriceCents.toDouble(), r.tiers[0].costPerChanceCents, 1e-6 * lot.basePriceCents)
            assertEquals(lot.simpleBets(n).toDouble(), r.tiers[0].times, 1e-9 * lot.simpleBets(n))
            val g = Compare.simpleGames(lot, lot.simpleBets(n))
            assertEquals(r.costCents, g.costCents)
            assertEquals(r.tiers[0].oneIn, g.tiers[0].oneIn, 1e-6 * r.tiers[0].oneIn)
        }
    }

    @Test fun betMatchesCaixaTable() {
        val r = Compare.bet(mega, 7)
        assertEquals(4200L, r.costCents)
        assertEquals(7_151_980L, Math.round(r.tiers[0].oneIn))
        assertEquals(44_981L, Math.round(r.tiers[1].oneIn))
        assertEquals(1_038L, Math.round(r.tiers[2].oneIn))
        assertEquals(7.0, r.tiers[0].times, 1e-9)
    }

    /** Expected number of winning simple games in a bet of n numbers is C(n,6) x (that of one game): so, per real, every bet is worth the same. */
    @Test fun expectedPrizesPerRealAreEqual() {
        for (lot in Lotteries.all) for (n in lot.minPick..minOf(lot.maxPick, lot.minPick + 5)) for (j in lot.minHits..lot.drawn) {
            var winners = 0.0
            for (k in 0..n) {
                val ways = lot.waysExactly(n, k).toDouble()
                // inside a bet with exactly k hits, the 6-number subsets with exactly j hits
                winners += ways * lot.choose(k, j) * lot.choose(n - k, lot.drawn - j)
            }
            val expected = lot.simpleBets(n).toDouble() * lot.waysExactly(lot.drawn, j).toDouble()
            assertEquals("${lot.id} n=$n j=$j", expected, winners, 1e-9 * expected)
        }
    }

    @Test fun cotaSharesTheChance() {
        val r = Compare.cota(mega, 10, 10)
        assertEquals(Compare.bet(mega, 10).costCents / 10, r.costCents)
        assertEquals(mega.simpleBets(10) / 10.0, r.tiers[0].times, 1e-9)
        assertEquals(600.0, r.tiers[0].costPerChanceCents, 1e-6)
    }

    @Test fun simpleGamesBeatNoOneAtLowerTiers() {
        val g = Compare.simpleGames(mega, 7)
        assertEquals(7.0, g.tiers[0].times, 1e-9)
        assertTrue(g.tiers[2].times in 6.9..7.0)
        assertTrue(g.approx)
    }

    @Test fun timesText() {
        assertEquals("7,0×", Compare.timesText(7.0))
        assertEquals("0,70×", Compare.timesText(0.7))
        assertEquals("38.760×", Compare.timesText(38760.0))
    }
}
