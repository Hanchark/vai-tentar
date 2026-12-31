package app.vaitentar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Export / import of saved games, bolões and preferences as a plain JSON file (local storage only). */
object Backup {
    const val FORMAT = 1

    class Summary(val games: Int, val boloes: Int, val prefsApplied: Boolean)

    fun fileName(): String = "vaitentar-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"

    fun export(c: Context): String {
        val prefs = JSONObject()
            .put("textLevel", Settings.textLevel(c))
            .put("lottery", Lotteries.current.id)
            .put("notify", Settings.notifyOn(c))
            .put("notifyLotteries", JSONArray(Settings.notifyLotteries(c).sorted()))
        return JSONObject()
            .put("app", "vaitentar").put("format", FORMAT).put("appVersion", BuildConfig.VERSION_NAME)
            .put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date()))
            .put("prefs", prefs)
            .put("games", Games.toJson(Games.all(c)))
            .put("boloes", Boloes.toJson(Boloes.all(c)))
            .toString(2)
    }

    class BadFile(msg: String) : Exception(msg)

    /** Validates and parses. Throws BadFile with a message fit for the user. */
    fun parse(json: String): Triple<JSONObject, List<SavedGame>, List<Bolao>> {
        val o = try { JSONObject(json) } catch (e: Exception) { throw BadFile("O arquivo não é um backup do Vai Tentar?.") }
        if (o.optString("app") != "vaitentar") throw BadFile("Esse arquivo não é um backup do Vai Tentar?.")
        if (o.optInt("format", 0) > FORMAT) throw BadFile("Esse backup é de uma versão mais nova do app. Atualize o Vai Tentar? e tente de novo.")
        val games = Games.parse((o.optJSONArray("games") ?: JSONArray()).toString())
        val boloes = Boloes.parse((o.optJSONArray("boloes") ?: JSONArray()).toString())
        return Triple(o, games, boloes)
    }

    /** merge = keep what is on the phone and add the file's games and bolões that are not there yet. */
    fun apply(c: Context, json: String, merge: Boolean): Summary {
        val (o, games, boloes) = parse(json)
        val curGames = Games.all(c)
        val curBoloes = Boloes.all(c)
        if (merge) {
            val key = { g: SavedGame -> g.lottery.id + ":" + g.nums.joinToString(",") }
            val have = curGames.map(key).toHashSet()
            val usedIds = curGames.map { it.id }.toHashSet()
            var next = System.currentTimeMillis()
            val add = games.filter { have.add(key(it)) }.map { g -> if (g.id in usedIds) SavedGame(next++, g.lottery, g.nums) else g }
            Games.replaceAll(c, curGames + add)
            val haveB = curBoloes.map { it.id }.toHashSet()
            Boloes.replaceAll(c, curBoloes + boloes.filter { haveB.add(it.id) })
        } else {
            Games.replaceAll(c, games); Boloes.replaceAll(c, boloes)
        }
        var applied = false
        o.optJSONObject("prefs")?.let { p ->
            if (p.has("textLevel")) { Settings.setTextLevel(c, p.optInt("textLevel", 1).coerceIn(0, 3)); applied = true }
            if (p.has("lottery")) { Settings.saveCurrentLottery(c, Lotteries.byId(p.optString("lottery"))); applied = true }
            val nl = p.optJSONArray("notifyLotteries")
            if (nl != null) Settings.setNotifyLotteries(c, (0 until nl.length()).map { nl.getString(it) }.filter { id -> Lotteries.all.any { it.id == id } }.toSet())
            if (p.has("notify")) { Settings.setNotify(c, p.optBoolean("notify", false)); applied = true }
        }
        return Summary(games.size, boloes.size, applied)
    }
}
