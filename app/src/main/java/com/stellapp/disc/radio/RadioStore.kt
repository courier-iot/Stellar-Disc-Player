package com.stellapp.disc.radio

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Your stations: favourites, links you added, recently played, and which stations keep failing. */
object RadioStore {
    private const val MAX_RECENT = 20
    /** After this many failures in a row a directory station is hidden (never favourites or yours). */
    const val FAILS_TO_HIDE = 3

    private var prefs: SharedPreferences? = null

    private val _favourites = MutableStateFlow<List<RadioStation>>(emptyList())
    val favourites: StateFlow<List<RadioStation>> = _favourites.asStateFlow()

    private val _mine = MutableStateFlow<List<RadioStation>>(emptyList())
    val mine: StateFlow<List<RadioStation>> = _mine.asStateFlow()

    private val _recent = MutableStateFlow<List<RadioStation>>(emptyList())
    val recent: StateFlow<List<RadioStation>> = _recent.asStateFlow()

    private val _fails = MutableStateFlow<Map<String, Int>>(emptyMap())
    val fails: StateFlow<Map<String, Int>> = _fails.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("radio", Context.MODE_PRIVATE)
        prefs = p
        _favourites.value = load(p, "favourites")
        _mine.value = load(p, "mine")
        _recent.value = load(p, "recent")
        _fails.value = try {
            val o = JSONObject(p.getString("fails", "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.optInt(it) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun load(p: SharedPreferences, key: String): List<RadioStation> = try {
        RadioStation.listFromJson(JSONArray(p.getString(key, "[]") ?: "[]"))
    } catch (e: Exception) {
        emptyList()
    }

    private fun save(key: String, list: List<RadioStation>) {
        prefs?.edit()?.putString(key, RadioStation.listToJson(list).toString())?.apply()
    }

    fun isFavourite(id: String): Boolean = _favourites.value.any { it.id == id }

    fun toggleFavourite(st: RadioStation) {
        val next = if (isFavourite(st.id)) _favourites.value.filterNot { it.id == st.id } else listOf(st) + _favourites.value
        _favourites.value = next
        save("favourites", next)
    }

    fun addMine(st: RadioStation) {
        val next = listOf(st) + _mine.value.filterNot { it.id == st.id || RadioMerge.key(it.url) == RadioMerge.key(st.url) }
        _mine.value = next
        save("mine", next)
    }

    fun removeMine(id: String) {
        val next = _mine.value.filterNot { it.id == id }
        _mine.value = next
        save("mine", next)
        if (isFavourite(id)) _favourites.value.firstOrNull { it.id == id }?.let { toggleFavourite(it) }
    }

    fun played(st: RadioStation) {
        val next = (listOf(st) + _recent.value.filterNot { it.id == st.id }).take(MAX_RECENT)
        _recent.value = next
        save("recent", next)
    }

    fun failed(id: String) = setFails(id, (_fails.value[id] ?: 0) + 1)

    fun worked(id: String) {
        if ((_fails.value[id] ?: 0) != 0) setFails(id, 0)
    }

    private fun setFails(id: String, n: Int) {
        val next = if (n <= 0) _fails.value - id else _fails.value + (id to n)
        _fails.value = next
        prefs?.edit()?.putString("fails", JSONObject(next as Map<*, *>).toString())?.apply()
    }

    /** Hidden from the directory: keeps failing, and isn't a favourite or one of yours. */
    fun unreliable(st: RadioStation): Boolean =
        st.source != RadioSource.MINE && (_fails.value[st.id] ?: 0) >= FAILS_TO_HIDE && !isFavourite(st.id)

    /** For backups. */
    fun toJson(): JSONObject = JSONObject()
        .put("favourites", RadioStation.listToJson(_favourites.value))
        .put("mine", RadioStation.listToJson(_mine.value))

    fun restore(o: JSONObject) {
        val favs = RadioStation.listFromJson(o.optJSONArray("favourites"))
        val mine = RadioStation.listFromJson(o.optJSONArray("mine"))
        _favourites.value = RadioMerge.merge(_favourites.value, favs).let { merged -> merged.distinctBy { it.id } }
        _mine.value = RadioMerge.merge(_mine.value, mine).distinctBy { it.id }
        save("favourites", _favourites.value)
        save("mine", _mine.value)
    }
}
