package app.vaitentar

import org.junit.Assert.*
import org.junit.Test

/** Every combination the app offers is built and checked exhaustively: no offered guarantee is taken on trust. */
class CoveringTest {
    private fun games(lot: Lottery, n: Int, t: Int, m: Int) = Covering.build(Fechamentos.spec(lot, n, t, m))

    @Test fun everyOfferedGuaranteeHoldsExhaustively() {
        val report = StringBuilder()
        var combos = 0
        for (lot in Lotteries.all) for (o in Fechamentos.options(lot)) {
            val row = StringBuilder("${lot.id} t=${o.t} m=${o.m}:")
            for (n in Fechamentos.minN(lot)..o.maxN) {
                val g = games(lot, n, o.t, o.m)
                // exhaustive check: EVERY t-subset of the n numbers meets some game in >= m numbers
                assertEquals("${lot.id} n=$n t=${o.t} m=${o.m}", -1, Covering.firstViolation(g, n, o.t, o.m))
                assertTrue("${lot.id} n=$n t=${o.t} m=${o.m}: ${g.size} games", g.size in 1..Fechamentos.MAX_GAMES)
                // valid games: right size, inside the n positions, all different
                for (x in g) { assertEquals(lot.drawn, Integer.bitCount(x)); assertTrue(x >= 0 && x < (1 shl n)) }
                assertEquals(g.size, g.toSet().size)
                row.append(" $n=${g.size}")
                combos++
            }
            report.append(row).append('\n')
        }
        java.io.File(System.getProperty("java.io.tmpdir"), "vt-fechamentos-report.txt").writeText(report.toString())
        println(report)
        assertTrue(combos > 100)
    }

    /** The offered maximum is the last size that stays within the limit (the next one is over, or beyond the biggest bet). */
    @Test fun offeredMaximumIsTight() {
        for (lot in Lotteries.all) for (o in Fechamentos.options(lot)) {
            assertTrue(o.maxN <= lot.maxPick && o.maxN <= Covering.MAX_N)
            if (o.maxN < minOf(lot.maxPick, Covering.MAX_N)) {
                val g = games(lot, o.maxN + 1, o.t, o.m)
                assertTrue("${lot.id} t=${o.t} m=${o.m} n=${o.maxN + 1} would be ${g.size}", g.size > Fechamentos.MAX_GAMES)
            }
        }
    }

    @Test fun costIsGamesTimesPrice() {
        val lot = Lotteries.MEGA
        val g = games(lot, 10, 4, 4)
        assertEquals(g.size * 600L, g.size * lot.costCents(lot.drawn))
        assertEquals(600L, lot.costCents(6))
    }

    @Test fun deterministic() {
        val a = games(Lotteries.MEGA, 12, 4, 4); val b = games(Lotteries.MEGA, 12, 4, 4)
        assertArrayEquals(a, b)
    }

    /** Hand-checked facts: with 7 numbers, "4 of the 6 drawn inside -> a quadra" needs 5 games, and no 4 games can do it. */
    @Test fun verifierAgreesWithBruteForceOnSmallCase() {
        val g = games(Lotteries.MEGA, 7, 4, 4)
        assertEquals(5, g.size)
        val all = Covering.subsets(7, 6)
        var anyFour = false
        for (a in all.indices) for (b in a + 1 until all.size) for (c in b + 1 until all.size) for (d in c + 1 until all.size)
            if (Covering.firstViolation(intArrayOf(all[a], all[b], all[c], all[d]), 7, 4, 4) == -1) anyFour = true
        assertFalse("4 games should not be enough", anyFour)
        // dropping any game of a result that is minimal breaks the guarantee
        for (i in g.indices) {
            val less = g.filterIndexed { j, _ -> j != i }.toIntArray()
            assertNotEquals(-1, Covering.firstViolation(less, 7, 4, 4))
        }
        // 7 numbers, all 6 drawn inside, 5 hits: one game (the 7-number bet has 7 simple games; one of them misses at most 1)
        assertEquals(1, games(Lotteries.MEGA, 7, 6, 5).size)
    }

    @Test fun verifierCatchesBadSets() {
        assertNotEquals(-1, Covering.firstViolation(intArrayOf(0b111111), 10, 4, 4))
        assertEquals(-1, Covering.firstViolation(intArrayOf(0b111111), 6, 4, 4))
        assertNotEquals(-1, Covering.firstViolation(IntArray(0), 8, 4, 4))
    }

    @Test fun toNumbersMapsPositions() {
        val picked = intArrayOf(3, 8, 15, 22, 41, 50, 58)
        assertArrayEquals(intArrayOf(3, 8, 15, 22, 41, 50), Covering.toNumbers(0b0111111, picked))
        assertArrayEquals(intArrayOf(8, 15, 22, 41, 50, 58), Covering.toNumbers(0b1111110, picked))
    }

    @Test fun subsetsAreComplete() {
        for (n in 1..12) for (r in 0..n) {
            val s = Covering.subsets(n, r)
            assertEquals(Covering.count(n, r).toInt(), s.size)
            assertEquals(s.size, s.toSet().size)
            for (x in s) { assertEquals(r, Integer.bitCount(x)); assertTrue(x < (1 shl n)) }
            assertEquals(s.toList(), s.sorted())
        }
    }

    @Test fun conditionChance() {
        val lot = Lotteries.MEGA
        // all 6 drawn among 20 picked = C(20,6)/C(60,6) = sena chance with 20 numbers
        assertEquals(lot.probability(20, 6), Fechamentos.conditionChance(lot, 20, 6), 1e-15)
        assertTrue(Fechamentos.conditionChance(lot, 10, 4) > Fechamentos.conditionChance(lot, 10, 5))
    }

    @Test fun offeredOptionsAreValidSpecs() {
        for (lot in Lotteries.all) for (o in Fechamentos.options(lot)) {
            assertTrue(Fechamentos.spec(lot, Fechamentos.minN(lot), o.t, o.m).valid)
            assertTrue(o.m >= lot.minHits && o.t <= lot.drawn && o.m <= o.t)
        }
    }
}
