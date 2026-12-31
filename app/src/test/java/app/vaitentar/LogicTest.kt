package app.vaitentar

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LogicTest {
    private val mega = Lotteries.MEGA
    private val loto = Lotteries.LOTOFACIL
    private val quina = Lotteries.QUINA
    private fun d(lot: Lottery, n: Int, vararg x: Int) = Draw(n, "01/01/2020", x.sortedArray(), IntArray(lot.tierCount), DoubleArray(lot.tierCount))
    private fun md(n: Int, vararg x: Int) = d(mega, n, *x)

    @Test fun csvRoundTrip() {
        val a = Draw(5, "09/04/1996", intArrayOf(4, 6, 9, 13, 20, 46), intArrayOf(0, 17, 2016), doubleArrayOf(0.0, 39413.4, 1.25))
        val b = Draw.fromCsv(a.toCsv(), mega)!!
        assertEquals(a.number, b.number); assertArrayEquals(a.nums, b.nums); assertEquals(39413.4, b.prizeOf(1), 0.0); assertEquals(19960409, b.dateKey)
        assertEquals(2016, b.winnersOf(2))
    }

    @Test fun csvWithFewerTiersAndOldFormat() {
        // early Quina draws only had 3 tiers; Mega rows from 1.0 are the same layout
        val q = Draw.fromCsv("1;13/03/1994;1,2,3,4,5;1;100.0;20;10.0;300;1.0", quina)!!
        assertEquals(100.0, q.prizeOf(0), 0.0); assertEquals(0, q.winnersOf(3))
        assertNotNull(Draw.fromCsv("3090;24/11/2026;10,14,27,28,47,57;0;0.0;41;38160.32;3800;588.18", mega))
        assertNull(Draw.fromCsv("1;01/01/2000;1,2,3;0;0", mega)) // wrong amount of numbers
    }

    @Test fun apiParsingMega() {
        val j = JSONObject("""{"numero":3090,"dataApuracao":"24/11/2026","listaDezenas":["10","14","27","28","47","57"],
          "listaRateioPremio":[{"faixa":1,"numeroDeGanhadores":0,"valorPremio":0.0},{"faixa":2,"numeroDeGanhadores":41,"valorPremio":38160.32},{"faixa":3,"numeroDeGanhadores":3800,"valorPremio":588.18}]}""")
        val x = Draw.fromApi(j, mega)!!
        assertEquals(3090, x.number); assertEquals(41, x.winnersOf(1)); assertEquals(588.18, x.prizeOf(2), 0.0); assertEquals(27, x.nums[2])
    }

    @Test fun apiParsingLotofacilAndQuina() {
        val j = JSONObject("""{"numero":3838,"dataApuracao":"25/11/2026","listaDezenas":["01","02","05","07","08","10","11","12","13","15","16","17","20","23","25"],
          "listaRateioPremio":[{"faixa":1,"numeroDeGanhadores":6,"valorPremio":204556.17},{"faixa":2,"numeroDeGanhadores":342,"valorPremio":1074.95},{"faixa":3,"numeroDeGanhadores":9514,"valorPremio":35.0},{"faixa":4,"numeroDeGanhadores":105484,"valorPremio":14.0},{"faixa":5,"numeroDeGanhadores":531107,"valorPremio":7.0}]}""")
        val x = Draw.fromApi(j, loto)!!
        assertEquals(15, x.nums.size); assertEquals(6, x.winnersOf(0)); assertEquals(7.0, x.prizeOf(4), 0.0)
        assertNull(Draw.fromApi(j, quina)) // wrong lottery
        val q = JSONObject("""{"numero":7172,"dataApuracao":"19/11/2026","listaDezenas":["04","11","40","45","48"],"listaRateioPremio":[]}""")
        assertEquals(5, Draw.fromApi(q, quina)!!.nums.size)
    }

    @Test fun checkGameMega() {
        val g = SavedGame(1, mega, intArrayOf(1, 2, 3, 4, 5, 6, 7))
        val r = Games.check(g, md(1, 2, 4, 6, 7, 40, 50))
        assertEquals(4, r.count); assertEquals("Quadra", r.tier); assertTrue(r.wins); assertArrayEquals(intArrayOf(2, 4, 6, 7), r.hits)
        val h = Games.history(g, listOf(md(1, 1, 2, 3, 4, 5, 6), md(2, 1, 2, 3, 4, 5, 60), md(3, 50, 51, 52, 53, 54, 55)))
        assertEquals(1, h[6]); assertEquals(1, h[5]); assertEquals(1, h[0])
    }

    @Test fun checkGameLotofacilAndQuina() {
        val lg = SavedGame(1, loto, (1..15).toList().toIntArray())
        val ld = d(loto, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 24, 25)
        val r = Games.check(lg, ld)
        assertEquals(13, r.count); assertTrue(r.wins); assertEquals("13 acertos", r.tier)
        val lose = Games.check(lg, d(loto, 2, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 21, 22, 23, 24))
        assertEquals(10, lose.count); assertFalse(lose.wins)
        val qg = SavedGame(2, quina, intArrayOf(1, 2, 3, 4, 5))
        val q = Games.check(qg, d(quina, 1, 1, 2, 70, 71, 72))
        assertEquals(2, q.count); assertTrue(q.wins); assertEquals("Duque", q.tier)
        assertFalse(Games.check(qg, d(quina, 2, 1, 60, 70, 71, 72)).wins)
    }

    @Test fun sequenceAndBalance() {
        assertTrue(Generator.hasRun(intArrayOf(5, 21, 22, 23, 40, 50), 3))
        assertFalse(Generator.hasRun(intArrayOf(5, 21, 22, 40, 41, 50), 3))
        assertTrue(Generator.balanced(mega, intArrayOf(1, 2, 3, 4, 5, 6)))
        assertFalse(Generator.balanced(mega, intArrayOf(2, 4, 6, 8, 10, 12)))
        assertTrue(Generator.balanced(loto, intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15)))
        assertFalse(Generator.balanced(loto, intArrayOf(2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24, 1, 3, 5)))
        assertTrue(Generator.balanced(quina, intArrayOf(1, 2, 3, 4, 5)))
        assertFalse(Generator.balanced(quina, intArrayOf(2, 4, 6, 8, 10)))
    }

    @Test fun generatorHonoursFiltersForEveryLottery() {
        for (lot in Lotteries.all) {
            val past = listOf(d(lot, 1, *(1..lot.drawn).toList().toIntArray()))
            val f = GenFilters(true, true, true)
            for (cnt in listOf(lot.minPick, lot.minPick + 1, (lot.minPick + lot.maxPick) / 2, lot.maxPick)) {
                val gs = Generator.many(lot, 5, cnt, f, past)
                assertEquals("${lot.id} $cnt", 5, gs.size)
                for (g in gs) {
                    assertEquals(cnt, g.size); assertEquals(cnt, g.toSet().size); assertTrue(g.all { it in 1..lot.pool })
                    assertFalse(Generator.hasRun(g, Generator.runLimit(lot))); assertTrue(Generator.balanced(lot, g)); assertFalse(Generator.isPastWinner(g, past))
                }
            }
        }
    }

    @Test fun statsBasics() {
        val ds = listOf(md(1, 1, 2, 3, 4, 5, 6), md(2, 1, 2, 3, 4, 5, 7), md(3, 1, 2, 3, 4, 8, 9))
        val s = Stats(mega, ds, ds)
        assertEquals(3, s.perNumber[0].count); assertEquals(0, s.perNumber[0].sinceLast)
        assertEquals(2, s.perNumber[5].sinceLast)
        assertEquals(1.0, s.sums.sumOf { it.expected } / 100.0, 1e-6)
        assertEquals(1.0, s.evenOdd.sumOf { it.expected } / 100.0, 1e-6)
    }

    @Test fun statsExpectedMeansPerLottery() {
        assertEquals(183.0, Stats(mega, emptyList(), emptyList()).expectedAverageSum, 1e-9) // 6 * 61 / 2
        assertEquals(195.0, Stats(loto, emptyList(), emptyList()).expectedAverageSum, 1e-9) // 15 * 26 / 2
        assertEquals(202.5, Stats(quina, emptyList(), emptyList()).expectedAverageSum, 1e-9) // 5 * 81 / 2
    }

    @Test fun v10GamesJsonStillLoads() {
        // 1.0 stored games without a lottery field
        val old = """[{"id":1700000000001,"n":[3,9,14,27,41,58]},{"id":1700000000002,"n":[1,2,3,4,5,6,7]}]"""
        val l = Games.parse(old)
        assertEquals(2, l.size); assertTrue(l.all { it.lottery == mega }); assertEquals(7, l[1].nums.size)
        val again = Games.parse(Games.toJson(l).toString())
        assertEquals(l.map { it.id }, again.map { it.id })
    }

    @Test fun gamesJsonKeepsLotteryAndDropsInvalid() {
        val l = listOf(SavedGame(1, loto, (1..16).toList().toIntArray()), SavedGame(2, quina, intArrayOf(5, 10, 15, 20, 80)))
        val back = Games.parse(Games.toJson(l).toString())
        assertEquals(listOf("lotofacil", "quina"), back.map { it.lottery.id })
        val bad = """[{"id":1,"l":"quina","n":[1,2,3]},{"id":2,"l":"quina","n":[1,2,3,4,81]},{"id":3,"l":"quina","n":[1,1,2,3,4]},{"id":4,"l":"quina","n":[1,2,3,4,5]}]"""
        assertEquals(listOf(4L), Games.parse(bad).map { it.id })
    }

    @Test fun backupRoundTripAndValidation() {
        val json = JSONObject().put("app", "vaitentar").put("format", 1)
            .put("prefs", JSONObject().put("textLevel", 2))
            .put("games", Games.toJson(listOf(SavedGame(9, mega, intArrayOf(1, 2, 3, 4, 5, 6)))))
            .put("boloes", Boloes.toJson(listOf(Bolao(5, "b", quina, 1, 5, 0, listOf(Person("a", 1), Person("b", 2)), 0, false, false)))).toString()
        val (o, g, b) = Backup.parse(json)
        assertEquals(1, g.size); assertEquals(1, b.size); assertEquals(2, o.getJSONObject("prefs").getInt("textLevel"))
        assertEquals(3, b[0].totalShares)
        for (bad in listOf("not json", "{}", """{"app":"outro","format":1}""", """{"app":"vaitentar","format":99}""")) {
            try { Backup.parse(bad); fail("should reject: $bad") } catch (e: Backup.BadFile) { assertTrue(e.message!!.isNotEmpty()) }
        }
    }

    @Test fun notificationDueWindow() {
        fun ms(y: Int, mo: Int, day: Int, h: Int, mi: Int): Long = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("America/Sao_Paulo")).apply { clear(); set(y, mo - 1, day, h, mi) }.timeInMillis
        // Thursday 26/11/2026 is a draw day for Mega/Lotofácil/Quina
        assertFalse(Notify.due(mega, "26/11/2026", ms(2026, 11, 26, 19, 0)))
        assertTrue(Notify.due(mega, "26/11/2026", ms(2026, 11, 26, 21, 0)))
        assertFalse(Notify.due(mega, "28/11/2026", ms(2026, 11, 26, 23, 0)))   // next draw is in the future
        assertTrue(Notify.due(mega, "24/11/2026", ms(2026, 11, 26, 9, 0)))     // missed a draw: catch up
        assertFalse(Notify.due(quina, "26/11/2026", ms(2026, 11, 26, 20, 45))) // Quina weekdays from 21h
        assertTrue(Notify.due(quina, "26/11/2026", ms(2026, 11, 26, 21, 30)))
        assertFalse(Notify.due(quina, "29/11/2026", ms(2026, 11, 29, 10, 0)))  // Sunday draw is from 11h
        assertTrue(Notify.due(quina, "29/11/2026", ms(2026, 11, 29, 12, 0)))
    }

    @Test fun bundledSnapshotsAreComplete() {
        val expected = mapOf(
            "megasena" to Triple(6, 60, "11/03/1996"), "lotofacil" to Triple(15, 25, "29/09/2003"), "quina" to Triple(5, 80, "13/03/1994"),
        )
        for (lot in Lotteries.all) {
            val f = File("src/main/assets/${lot.id}.csv")
            if (!f.exists()) continue
            val ds = LotteryData(lot).parseCsv(f.readText())
            assertTrue("${lot.id} size ${ds.size}", ds.size >= 3000)
            assertEquals((1..ds.size).toList(), ds.map { it.number })
            val (k, pool, first) = expected.getValue(lot.id)
            assertTrue(ds.all { it.nums.toSet().size == k && it.nums.all { n -> n in 1..pool } })
            assertEquals(first, ds[0].date)
            val dates = ds.map { it.dateKey }
            // Caixa's own data has a single out-of-order date (Quina concurso 380); tolerate a couple of those
            assertTrue("${lot.id} dates", dates.zipWithNext().count { it.second < it.first } <= 2)
        }
        val m = File("src/main/assets/megasena.csv")
        if (m.exists()) assertArrayEquals(intArrayOf(4, 5, 30, 33, 41, 52), LotteryData(mega).parseCsv(m.readText())[0].nums)
    }
}
