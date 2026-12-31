package app.vaitentar

import org.junit.Assert.*
import org.junit.Test

class BolaoTest {
    private fun bolao(people: List<Int>, prize: Long, net: Boolean = false, perCota: Boolean = false, fee: Int = 0, games: Int = 2, picks: Int = 6, lot: Lottery = Lotteries.MEGA) =
        Bolao(1, "t", lot, games, picks, fee, people.mapIndexed { i, s -> Person("P$i", s) }, prize, net, perCota)

    @Test fun irUsesCurrentThresholdAndRate() {
        assertEquals(30, BolaoCalc.IR_RATE_PERCENT)
        assertEquals(242_880L, BolaoCalc.IR_THRESHOLD_CENTS)
        assertEquals(0L, BolaoCalc.irCents(242_880L))
        assertEquals(0L, BolaoCalc.irCents(100_00L))
        assertEquals(30L, BolaoCalc.irCents(242_880L + 100))
        // Receita example: R$ 10.000,00 -> base 7.571,20 -> IR 2.271,36
        assertEquals(227_136L, BolaoCalc.irCents(1_000_000L))
        assertEquals(30_000_000L - 0L, BolaoCalc.irCents(100_000_000L + 242_880L) )
    }

    @Test fun allocateAddsUpExactly() {
        for (total in listOf(0L, 1L, 100L, 1_000L, 1_234_567L, 999_999_999L)) for (w in listOf(listOf(1), listOf(1, 1), listOf(1, 1, 1), listOf(3, 1, 7), listOf(5, 5, 5, 5, 5, 5, 5))) {
            val a = BolaoCalc.allocate(total, w)
            assertEquals(total, a.sum()); assertTrue(a.all { it >= 0 })
        }
        assertEquals(listOf(34L, 33L, 33L), BolaoCalc.allocate(100, listOf(1, 1, 1)).sortedDescending())
        assertEquals(listOf(600L, 300L), BolaoCalc.allocate(900, listOf(2, 1)))
    }

    @Test fun costSplitAndFees() {
        val b = bolao(listOf(1, 1, 1), 0, games = 2, picks = 6) // 2 games x 6,00 = 12,00 over 3
        assertEquals(1200L, b.totalCostCents)
        val r = BolaoCalc.compute(b)
        assertEquals(listOf(400L, 400L, 400L), r.shares.map { it.payCents })
        val rf = BolaoCalc.compute(bolao(listOf(1, 1, 1), 0, fee = 20))
        assertEquals(listOf(80L, 80L, 80L), rf.shares.map { it.feeCents })
        assertEquals(240L, rf.totalFeeCents)
    }

    @Test fun unequalSharesAndLotofacilCost() {
        val b = bolao(listOf(2, 1, 1), 0, games = 3, picks = 16, lot = Lotteries.LOTOFACIL) // 3 x 56,00 = 168,00
        assertEquals(16_800L, b.totalCostCents)
        val r = BolaoCalc.compute(b)
        assertEquals(listOf(8_400L, 4_200L, 4_200L), r.shares.map { it.payCents })
    }

    @Test fun grossWholeTicketTaxesOnce() {
        val r = BolaoCalc.compute(bolao(listOf(1, 1), 1_000_000L)) // R$ 10.000 gross
        assertEquals(227_136L, r.totalTaxCents)
        assertEquals(1_000_000L - 227_136L, r.prizeNetCents)
        assertEquals(r.prizeNetCents, r.shares.sumOf { it.netCents })
        assertEquals(1_000_000L, r.shares.sumOf { it.grossCents })
    }

    @Test fun grossPerCotaUsesEachThreshold() {
        // R$ 4.000 each: tax is 30% of (4000 - 2428,80) per person
        val r = BolaoCalc.compute(bolao(listOf(1, 1), 800_000L, perCota = true))
        assertEquals(2 * BolaoCalc.irCents(400_000L), r.totalTaxCents)
        // small prize split below threshold pays no tax per cota, but does for the whole ticket
        val small = bolao(listOf(1, 1), 400_000L, perCota = true)
        assertEquals(0L, BolaoCalc.compute(small).totalTaxCents)
        assertTrue(BolaoCalc.compute(bolao(listOf(1, 1), 400_000L)).totalTaxCents > 0)
    }

    @Test fun netPrizeIsJustSplit() {
        val r = BolaoCalc.compute(bolao(listOf(1, 1, 1), 1_000_001L, net = true))
        assertEquals(0L, r.totalTaxCents)
        assertEquals(1_000_001L, r.shares.sumOf { it.netCents })
    }

    @Test fun jsonRoundTripAndValidation() {
        val b = bolao(listOf(2, 1), 123_456L, net = true, fee = 10, games = 3, picks = 7)
        val back = Bolao.fromJson(b.toJson())!!
        assertEquals(b.name, back.name); assertEquals(3, back.games); assertEquals(7, back.picks); assertEquals(10, back.feePct)
        assertEquals(123_456L, back.prizeCents); assertTrue(back.prizeIsNet); assertEquals(listOf(2, 1), back.people.map { it.shares })
        val bad = b.toJson().put("picks", 3)
        assertNull(Bolao.fromJson(bad))
    }

    @Test fun parseMoney() {
        assertEquals(150_000_000L, BolaoCalc.parseMoneyCents("1.500.000,00"))
        assertEquals(150_050L, BolaoCalc.parseMoneyCents("1500,5"))
        assertEquals(150_050L, BolaoCalc.parseMoneyCents("R$ 1500.50"))
        assertEquals(200_000L, BolaoCalc.parseMoneyCents("2.000"))
        assertEquals(1000L, BolaoCalc.parseMoneyCents("10"))
        assertNull(BolaoCalc.parseMoneyCents("")); assertNull(BolaoCalc.parseMoneyCents("abc")); assertNull(BolaoCalc.parseMoneyCents("-5"))
    }
}
