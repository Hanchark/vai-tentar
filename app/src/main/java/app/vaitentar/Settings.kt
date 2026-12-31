package app.vaitentar

import android.content.Context

/** Small app settings (everything is local to the device). */
object Settings {
    private fun p(c: Context) = c.getSharedPreferences("vt_settings", Context.MODE_PRIVATE)

    fun loadCurrentLottery(c: Context) { Lotteries.current = Lotteries.byId(p(c).getString("lottery", "megasena")) }
    fun saveCurrentLottery(c: Context, lot: Lottery) { Lotteries.current = lot; p(c).edit().putString("lottery", lot.id).apply() }

    fun notifyOn(c: Context) = p(c).getBoolean("notify", false)
    fun setNotify(c: Context, on: Boolean) { p(c).edit().putBoolean("notify", on).apply() }

    /** Lotteries the user wants a notice for. Default: all. */
    fun notifyLotteries(c: Context): Set<String> = p(c).getStringSet("notify_lotteries", Lotteries.all.map { it.id }.toSet()) ?: emptySet()
    fun setNotifyLottery(c: Context, id: String, on: Boolean) {
        val s = notifyLotteries(c).toMutableSet(); if (on) s.add(id) else s.remove(id)
        p(c).edit().putStringSet("notify_lotteries", s).apply()
    }
    fun setNotifyLotteries(c: Context, ids: Set<String>) { p(c).edit().putStringSet("notify_lotteries", ids).apply() }

    fun textLevel(c: Context) = c.getSharedPreferences("vt_ui", Context.MODE_PRIVATE).getInt("level", 1)
    fun setTextLevel(c: Context, level: Int) { c.getSharedPreferences("vt_ui", Context.MODE_PRIVATE).edit().putInt("level", level).apply(); Ui.level = level.coerceIn(0, 3) }

    fun lastCheckMs(c: Context) = p(c).getLong("last_check", 0L)
    fun setLastCheck(c: Context, ms: Long) { p(c).edit().putLong("last_check", ms).apply() }
}
