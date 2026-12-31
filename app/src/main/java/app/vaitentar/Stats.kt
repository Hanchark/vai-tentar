package app.vaitentar

import kotlin.math.max
import kotlin.math.sqrt

class NumStat(val number: Int, val count: Int, val percent: Double, val sinceLast: Int, val maxGap: Int)

class Bucket(val label: String, val count: Int, val percent: Double, val expected: Double)

/** Statistics over a list of draws (ascending by number). `all` is the full history, used for "atraso". */
class Stats(val lot: Lottery, val period: List<Draw>, all: List<Draw>) {
    val total = period.size
    val perNumber: List<NumStat>
    val evenOdd: List<Bucket>
    val sums: List<Bucket>
    val expectedAverageSum: Double

    init {
        val pool = lot.pool
        val cnt = IntArray(pool + 1)
        for (d in period) for (n in d.nums) cnt[n]++
        val last = IntArray(pool + 1); val gap = IntArray(pool + 1); val prev = IntArray(pool + 1)
        all.forEachIndexed { i, d ->
            for (n in d.nums) { gap[n] = max(gap[n], i + 1 - prev[n] - 1); prev[n] = i + 1; last[n] = i + 1 }
        }
        perNumber = (1..pool).map { n ->
            NumStat(n, cnt[n], if (total == 0) 0.0 else cnt[n] * 100.0 / total, all.size - last[n], max(gap[n], all.size - last[n]))
        }

        val eo = IntArray(lot.drawn + 1)
        for (d in period) eo[d.evens]++
        evenOdd = (0..lot.drawn).map { k ->
            Bucket("$k par${if (k == 1) "" else "es"} e ${lot.drawn - k} ímpar${if (lot.drawn - k == 1) "" else "es"}", eo[k],
                if (total == 0) 0.0 else eo[k] * 100.0 / total, lot.evenProbability(k) * 100)
        }

        // Sum ranges: 6 equal-width bands around the exact mean + two open ends, widths adapted to each lottery.
        val ways = lot.sumWays
        val totalWays = lot.totalCombinations.toDouble()
        var mean = 0.0
        for (s in ways.indices) mean += s * ways[s] / totalWays
        var varc = 0.0
        for (s in ways.indices) varc += (s - mean) * (s - mean) * ways[s] / totalWays
        expectedAverageSum = mean
        val sd = sqrt(varc)
        val width = max(2, (Math.round(sd * 0.75 / 5.0) * 5).toInt().let { if (it < 5) Math.round(sd * 0.75).toInt().coerceAtLeast(2) else it })
        val start = (Math.round(mean / width) * width - 3 * width).toInt()
        val bounds = (0..6).map { start + it * width } // 7 boundaries -> 8 buckets
        val labels = ArrayList<String>()
        labels += "até ${bounds[0] - 1}"
        for (i in 0 until 6) labels += "${bounds[i]} a ${bounds[i + 1] - 1}"
        labels += "${bounds[6]} ou mais"
        val sc = IntArray(8)
        fun bucketOf(s: Int): Int { for (i in 0..6) if (s < bounds[i]) return i; return 7 }
        for (d in period) sc[bucketOf(d.sum)]++
        val exp = DoubleArray(8)
        for (s in ways.indices) exp[bucketOf(s)] += ways[s] * 100.0 / totalWays
        sums = (0 until 8).map { b -> Bucket(labels[b], sc[b], if (total == 0) 0.0 else sc[b] * 100.0 / total, exp[b]) }
    }

    val mostFrequent: List<NumStat> get() = perNumber.sortedWith(compareByDescending<NumStat> { it.count }.thenBy { it.number })
    val mostOverdue: List<NumStat> get() = perNumber.sortedWith(compareByDescending<NumStat> { it.sinceLast }.thenBy { it.number })
    val averageSum: Double get() = if (total == 0) 0.0 else period.sumOf { it.sum }.toDouble() / total
}
