package com.ejl191.calories

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ejl191.calories.core.*
import com.ejl191.calories.ui.Look
import com.ejl191.calories.widget.WidgetConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.Locale

@Serializable
data class Settings(
    val units: UnitChoice = UnitPreset.forCountry(Locale.getDefault().country).choice,
    val look: Look = Look.CLOCK,
    val plan: Plan = Plan(),
)

/** A food the person has used or made, with how they last measured it. */
data class KnownFood(val food: Food, val starred: Boolean, val last: Serving?)

/** Everything for one day. */
data class Day(val date: LocalDate, val entries: List<Entry>, val goals: Goals, val waterMl: Double) {
    val eaten: Nutrients = entries.map { it.nutrients }.total()
}

/** Everything the person has logged. Stays on the phone. Call from a background thread. */
class Diary(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
    private val db: SQLiteDatabase by lazy { Tables(context.applicationContext).writableDatabase }
    private val state by lazy { MutableStateFlow(readSettings()) }
    private val revision = MutableStateFlow(0L)

    /** Changes whenever anything is saved. */
    val changes: StateFlow<Long> = revision
    val settings: StateFlow<Settings> get() = state

    /** Runs after each save, on the saving thread. The widget listens here. */
    var onChange: () -> Unit = {}

    // Settings and goals

    fun updateSettings(today: LocalDate = LocalDate.now(), change: (Settings) -> Settings) = save {
        val next = change(state.value)
        put("setting", "name" to "settings", "json" to json.encodeToString(next))
        state.value = next
        recordGoals(today)
    }

    /** Goals are dated, so changing them today does not rewrite how earlier days went. */
    private fun recordGoals(today: LocalDate) {
        val goals = state.value.plan.goals(latestWeight(today)?.kg, today)
        if (goals != datedGoals(today)) put("goal", "date" to today.toString(), "json" to json.encodeToString(goals))
    }

    private fun datedGoals(date: LocalDate): Goals? =
        first("SELECT json FROM goal WHERE date <= ? ORDER BY date DESC LIMIT 1", "$date") { decode<Goals>(it.getString(0)) }

    fun goalsOn(date: LocalDate): Goals =
        datedGoals(date)
            ?: first("SELECT json FROM goal ORDER BY date LIMIT 1") { decode<Goals>(it.getString(0)) }
            ?: state.value.plan.goals(latestWeight(date)?.kg, date)

    // Entries

    fun day(date: LocalDate) = Day(
        date, all("SELECT json FROM entry WHERE date = ? ORDER BY meal, added, id", "$date") { decode<Entry>(it.getString(0)) }.filterNotNull(),
        goalsOn(date), water(date),
    )

    /** Saves new entries or replaces ones with the same id, and remembers how each food was measured. */
    fun putEntries(entries: List<Entry>, now: Long = System.currentTimeMillis()) = save {
        // Whatever applied when logging began, even if it was never chosen, is part of history.
        if (first("SELECT 1 FROM goal LIMIT 1") { true } == null) recordGoals(LocalDate.now())
        for (e in entries) {
            val n = e.nutrients
            val isNew = first("SELECT 1 FROM entry WHERE id = ?", e.id) { true } == null
            put(
                "entry", "id" to e.id, "date" to e.date, "meal" to e.meal.ordinal, "added" to e.added,
                "kcal" to n.kcal, "protein" to n.protein, "carbs" to n.carbs, "fat" to n.fat, "json" to json.encodeToString(e),
            )
            remember(e.item.food)
            db.execSQL(
                "UPDATE food SET last = ?, used = ?, uses = uses + ? WHERE id = ?",
                arrayOf<Any>(json.encodeToString(e.item.serving), now, if (isNew) 1 else 0, e.item.food.id),
            )
        }
    }

    fun removeEntries(ids: List<String>) = save { ids.forEach { db.delete("entry", "id = ?", arrayOf(it)) } }

    /** One total per day from [from] to [to], including days with nothing logged. */
    fun totals(from: LocalDate, to: LocalDate): List<DayTotal> {
        val range = arrayOf("$from", "$to")
        val eaten = all("SELECT date, SUM(kcal), SUM(protein), SUM(carbs), SUM(fat) FROM entry WHERE date BETWEEN ? AND ? GROUP BY date", *range) {
            it.getString(0) to Nutrients(it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4))
        }.toMap()
        val water = all("SELECT date, ml FROM water WHERE date BETWEEN ? AND ?", *range) { it.getString(0) to it.getDouble(1) }.toMap()
        val goals = all("SELECT date, json FROM goal WHERE date <= ? ORDER BY date", "$to") { c -> decode<Goals>(c.getString(1))?.let { c.getString(0) to it } }.filterNotNull()
        val fallback = goals.firstOrNull()?.second ?: goalsOn(to)
        return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.map { d ->
            val key = "$d"
            DayTotal(d, eaten[key], goals.lastOrNull { it.first <= key }?.second ?: fallback, water[key] ?: 0.0)
        }.toList()
    }

    // Foods

    /** Adds the food if it is new. An existing one keeps its star and history. */
    private fun remember(food: Food) {
        db.execSQL(
            "INSERT OR IGNORE INTO food (id, barcode, own, json) VALUES (?, ?, ?, ?)",
            arrayOf<Any?>(food.id, food.barcode, if (food.source == Source.OWN) 1 else 0, json.encodeToString(food)),
        )
    }

    /** Saves a food the person made or edited. */
    fun putFood(food: Food) = save {
        remember(food)
        db.execSQL("UPDATE food SET json = ?, barcode = ? WHERE id = ?", arrayOf<Any?>(json.encodeToString(food), food.barcode, food.id))
    }

    fun star(food: Food, on: Boolean) = save {
        remember(food)
        db.execSQL("UPDATE food SET starred = ? WHERE id = ?", arrayOf<Any>(if (on) 1 else 0, food.id))
    }

    /** Takes a food off every list. Days that used it keep their own copy. */
    fun forgetFood(id: String) = save { db.delete("food", "id = ?", arrayOf(id)) }

    fun food(id: String): KnownFood? = first("SELECT json, starred, last FROM food WHERE id = ?", id, read = ::known)
    fun favorites(): List<KnownFood> = known("starred = 1 ORDER BY uses DESC, used DESC")
    fun recent(limit: Int = 40): List<KnownFood> = known("used > 0 ORDER BY used DESC LIMIT $limit")
    fun ownFoods(): List<KnownFood> = known("own = 1 ORDER BY used DESC, rowid DESC")
    fun allFoods(): List<KnownFood> = known("1 ORDER BY uses DESC")
    fun byBarcode(code: String): KnownFood? = known("barcode IS NOT NULL ORDER BY own DESC, used DESC").firstOrNull { OpenFoodFacts.sameBarcode(it.food.barcode, code) }

    private fun known(where: String) = all("SELECT json, starred, last FROM food WHERE $where", read = ::known).filterNotNull()
    private fun known(c: Cursor): KnownFood? =
        decode<Food>(c.getString(0))?.let { KnownFood(it, c.getInt(1) == 1, c.getString(2)?.let { s -> decode<Serving>(s) }) }

    // Saved meals

    fun meals(): List<SavedMeal> = all("SELECT json FROM meal ORDER BY used DESC") { decode<SavedMeal>(it.getString(0)) }.filterNotNull()
    fun putMeal(meal: SavedMeal, now: Long = System.currentTimeMillis()) = save { put("meal", "id" to meal.id, "used" to now, "json" to json.encodeToString(meal)) }
    fun removeMeal(id: String) = save { db.delete("meal", "id = ?", arrayOf(id)) }

    // Water and weight

    fun water(date: LocalDate): Double = first("SELECT ml FROM water WHERE date = ?", "$date") { it.getDouble(0) } ?: 0.0
    fun addWater(date: LocalDate, ml: Double) = save { put("water", "date" to "$date", "ml" to (water(date) + ml).coerceAtLeast(0.0)) }

    fun weights(): List<WeighIn> = all("SELECT date, kg FROM weight ORDER BY date") { WeighIn(LocalDate.parse(it.getString(0)), it.getDouble(1)) }
    fun latestWeight(on: LocalDate = LocalDate.now()): WeighIn? =
        first("SELECT date, kg FROM weight WHERE date <= ? ORDER BY date DESC LIMIT 1", "$on") { WeighIn(LocalDate.parse(it.getString(0)), it.getDouble(1)) }

    /** A new weight can change the suggested limit, from today on. */
    fun putWeight(date: LocalDate, kg: Double, today: LocalDate = LocalDate.now()) = save { put("weight", "date" to "$date", "kg" to kg); recordGoals(today) }
    fun removeWeight(date: LocalDate, today: LocalDate = LocalDate.now()) = save { db.delete("weight", "date = ?", arrayOf("$date")); recordGoals(today) }

    // Widgets

    fun widget(id: Int): WidgetConfig = first("SELECT json FROM setting WHERE name = ?", "widget:$id") { decode<WidgetConfig>(it.getString(0)) } ?: WidgetConfig()
    fun putWidget(id: Int, config: WidgetConfig) = save { put("setting", "name" to "widget:$id", "json" to json.encodeToString(config)) }
    fun removeWidget(id: Int) = save { db.delete("setting", "name = ?", arrayOf("widget:$id")) }

    // Plumbing

    @Synchronized
    private fun save(work: () -> Unit) {
        db.beginTransaction()
        try {
            work()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        revision.value++
        onChange()
    }

    private fun readSettings(): Settings = first("SELECT json FROM setting WHERE name = 'settings'") { decode<Settings>(it.getString(0)) } ?: Settings()

    private inline fun <reified T> decode(s: String): T? = runCatching { json.decodeFromString<T>(s) }.getOrNull()

    private fun put(table: String, vararg values: Pair<String, Any?>) {
        val row = ContentValues().apply {
            for ((k, v) in values) when (v) {
                is String -> put(k, v); is Double -> put(k, v); is Int -> put(k, v); is Long -> put(k, v)
                else -> error("Unsupported value for $k")
            }
        }
        db.insertWithOnConflict(table, null, row, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) { "Could not save to $table" } }
    }

    private fun <T> all(sql: String, vararg args: String, read: (Cursor) -> T): List<T> =
        db.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }

    private fun <T> first(sql: String, vararg args: String, read: (Cursor) -> T): T? =
        db.rawQuery(sql, args).use { c -> if (c.moveToNext()) read(c) else null }

    private class Tables(context: Context) : SQLiteOpenHelper(context, "diary.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) = listOf(
            "CREATE TABLE entry (id TEXT PRIMARY KEY, date TEXT NOT NULL, meal INTEGER NOT NULL, added INTEGER NOT NULL, kcal REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL, json TEXT NOT NULL)",
            "CREATE INDEX entry_date ON entry (date)",
            "CREATE TABLE food (id TEXT PRIMARY KEY, barcode TEXT, own INTEGER NOT NULL DEFAULT 0, starred INTEGER NOT NULL DEFAULT 0, used INTEGER NOT NULL DEFAULT 0, uses INTEGER NOT NULL DEFAULT 0, last TEXT, json TEXT NOT NULL)",
            "CREATE TABLE meal (id TEXT PRIMARY KEY, used INTEGER NOT NULL, json TEXT NOT NULL)",
            "CREATE TABLE goal (date TEXT PRIMARY KEY, json TEXT NOT NULL)",
            "CREATE TABLE water (date TEXT PRIMARY KEY, ml REAL NOT NULL)",
            "CREATE TABLE weight (date TEXT PRIMARY KEY, kg REAL NOT NULL)",
            "CREATE TABLE setting (name TEXT PRIMARY KEY, json TEXT NOT NULL)",
        ).forEach(db::execSQL)

        override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = Unit
    }
}
