package app.vaitentar

/**
 * Fechamentos (covering designs).
 *
 * Positions 0..n-1 stand for the n numbers the user picked. A "game" is a k-subset of positions (an Int bitmask).
 * Guarantee (t, m): whenever t of the numbers drawn are among the n picked, at least one game has m or more of them.
 * Targets = every t-subset of the n positions; a game covers a target when popcount(game and target) >= m.
 * The builder is a deterministic greedy cover with exact incremental gains and a redundancy-removal pass.
 * It does not promise the smallest possible set; [firstViolation] checks the guarantee exhaustively.
 */
object Covering {
    const val MAX_N = 20

    /** n numbers picked, k numbers per game (= numbers drawn), guarantee t / m. */
    class Spec(val k: Int, val n: Int, val t: Int, val m: Int) {
        val valid get() = k in 1..15 && n in k..MAX_N && m >= 1 && t in m..k && t <= n
    }

    private fun choose(n: Int, r: Int): Long {
        if (r < 0 || r > n) return 0
        var x = 1L
        val rr = minOf(r, n - r)
        for (i in 1..rr) x = x * (n - rr + i) / i
        return x
    }

    fun count(n: Int, r: Int): Long = choose(n, r)

    /** All masks with r bits set inside the low n bits, ascending (= colex order). */
    fun subsets(n: Int, r: Int): IntArray {
        val total = choose(n, r).toInt()
        val out = IntArray(total)
        if (r == 0) { if (total == 1) out[0] = 0; return out }
        var x = (1 shl r) - 1
        val limit = 1L shl n
        var i = 0
        while (x.toLong() < limit && i < total) {
            out[i++] = x
            val c = x and -x
            val rr = x + c
            x = (((rr xor x) ushr 2) / c) or rr
            if (x <= 0) break
        }
        return out
    }

    /** All r-subsets of the bits of `mask`, as masks. */
    private fun subsetsOf(mask: Int, r: Int): IntArray {
        val pos = IntArray(Integer.bitCount(mask))
        var p = 0; var mm = mask
        while (mm != 0) { pos[p++] = Integer.numberOfTrailingZeros(mm); mm = mm and (mm - 1) }
        val s = pos.size
        if (r < 0 || r > s) return IntArray(0)
        if (r == 0) return intArrayOf(0)
        val comp = subsets(s, r)
        return IntArray(comp.size) { i ->
            var c = comp[i]; var out = 0
            while (c != 0) { val b = Integer.numberOfTrailingZeros(c); out = out or (1 shl pos[b]); c = c and (c - 1) }
            out
        }
    }

    /** Calls f for every sizeX-subset X of the n positions with popcount(X and a) >= m. */
    private inline fun forEachMeeting(a: Int, n: Int, sizeX: Int, m: Int, f: (Int) -> Unit) {
        val full = (1 shl n) - 1
        val aSize = Integer.bitCount(a)
        val rest = full and a.inv()
        val lo = maxOf(m, sizeX - (n - aSize))
        val hi = minOf(sizeX, aSize)
        for (j in lo..hi) {
            val inA = subsetsOf(a, j)
            val outA = subsetsOf(rest, sizeX - j)
            for (x in inA) for (y in outA) f(x or y)
        }
    }

    /** Games (k-subsets of positions, ascending) that satisfy the guarantee. */
    fun build(spec: Spec): IntArray {
        require(spec.valid) { "invalid covering spec" }
        val k = spec.k; val n = spec.n; val t = spec.t; val m = spec.m
        if (n == k) return intArrayOf((1 shl n) - 1)
        val cands = subsets(n, k)
        val targets = subsets(n, t)
        // rank of a mask inside its own size class (candidates and targets have different sizes, or the same class when t == k)
        val rank = IntArray(1 shl n)
        for (i in cands.indices) rank[cands[i]] = i
        for (i in targets.indices) rank[targets[i]] = i
        val covered = BooleanArray(targets.size)
        val gain = IntArray(cands.size)
        // by symmetry every candidate covers the same number of targets
        var per = 0
        forEachMeeting(cands[0], n, t, m) { per++ }
        java.util.Arrays.fill(gain, per)
        var left = targets.size
        val chosen = ArrayList<Int>()
        while (left > 0) {
            var best = 0; var bg = -1
            for (i in gain.indices) if (gain[i] > bg) { bg = gain[i]; best = i }
            val g = cands[best]
            chosen.add(g)
            forEachMeeting(g, n, t, m) { tg ->
                val ti = rank[tg]
                if (!covered[ti]) {
                    covered[ti] = true; left--
                    forEachMeeting(tg, n, k, m) { c -> gain[rank[c]]-- }
                }
            }
        }
        // drop games that became redundant (all their targets are covered by other games), latest first
        val cnt = IntArray(targets.size)
        for (g in chosen) forEachMeeting(g, n, t, m) { tg -> cnt[rank[tg]]++ }
        val keep = BooleanArray(chosen.size) { true }
        for (i in chosen.indices.reversed()) {
            var redundant = true
            forEachMeeting(chosen[i], n, t, m) { tg -> if (cnt[rank[tg]] < 2) redundant = false }
            if (redundant) { keep[i] = false; forEachMeeting(chosen[i], n, t, m) { tg -> cnt[rank[tg]]-- } }
        }
        return chosen.filterIndexed { i, _ -> keep[i] }.sorted().toIntArray()
    }

    /** Exhaustive check, independent of [build]: the first uncovered t-subset (mask), or -1 when the guarantee holds. */
    fun firstViolation(games: IntArray, n: Int, t: Int, m: Int): Int {
        for (tg in subsets(n, t)) {
            var ok = false
            for (g in games) if (Integer.bitCount(g and tg) >= m) { ok = true; break }
            if (!ok) return tg
        }
        return -1
    }

    /** Maps position masks to the user's numbers (sorted). `picked` must be sorted, size n. */
    fun toNumbers(mask: Int, picked: IntArray): IntArray {
        val out = ArrayList<Int>()
        for (i in picked.indices) if (mask and (1 shl i) != 0) out.add(picked[i])
        return out.sorted().toIntArray()
    }
}

/** What the app offers. Every (lottery, n, t, m) listed here is verified exhaustively by CoveringTest. */
object Fechamentos {
    /** Largest set of games the app will build and show. */
    const val MAX_GAMES = 200

    /** Guarantee: if at least t of the drawn numbers are among the picked ones, some game has m or more hits. */
    class Option(val t: Int, val m: Int, val maxN: Int)

    fun minN(lot: Lottery) = lot.minPick + 1

    fun options(lot: Lottery): List<Option> = when (lot.id) {
        "megasena" -> listOf(Option(4, 4, 16), Option(5, 4, 20), Option(6, 4, 20), Option(5, 5, 12), Option(6, 5, 15))
        "lotofacil" -> listOf(Option(15, 11, 20), Option(15, 12, 20), Option(15, 13, 20), Option(15, 14, 19))
        "quina" -> listOf(Option(3, 2, 15), Option(4, 2, 15), Option(5, 2, 15), Option(3, 3, 15), Option(4, 3, 15), Option(5, 3, 15),
            Option(4, 4, 13), Option(5, 4, 15))
        else -> emptyList()
    }

    fun option(lot: Lottery, t: Int, m: Int): Option? = options(lot).firstOrNull { it.t == t && it.m == m }
    fun prizes(lot: Lottery): List<Int> = options(lot).map { it.m }.distinct().sorted()
    fun conditions(lot: Lottery, m: Int): List<Int> = options(lot).filter { it.m == m }.map { it.t }.sorted()

    /** Chance (0..1) that at least t of the drawn numbers are among the n picked ones. */
    fun conditionChance(lot: Lottery, n: Int, t: Int): Double = (t..lot.drawn).sumOf { lot.probability(n, it) }

    fun spec(lot: Lottery, n: Int, t: Int, m: Int) = Covering.Spec(lot.drawn, n, t, m)
}
