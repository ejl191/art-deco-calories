package com.ejl191.calories

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ejl191.calories.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class CaloriesViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app), Actions {
    private val calories = app as CaloriesApp
    private val diary = calories.diary
    private val photos = LabelPhotos(app)
    private val io = Dispatchers.IO

    val settings: StateFlow<Settings> = diary.settings

    // Where the person is

    private val stack = handle.getStateFlow("pages", "[]")
    val pages: StateFlow<List<Page>> = stack.map(::decode).stateIn(viewModelScope, SharingStarted.Eagerly, decode(stack.value))
    private fun decode(s: String) = runCatching { Json.decodeFromString<List<Page>>(s) }.getOrDefault(emptyList())
    private fun go(change: (List<Page>) -> List<Page>) { handle["pages"] = Json.encodeToString(change(decode(stack.value))) }

    override fun open(page: Page) {
        if (page is Page.Add) {
            find("")
            online.value = Online()
            viewModelScope.launch(io) { calories.library } // Reads the foods now, so the first search is quick.
        }
        if (page is Page.Edit) labels.value = Label(labels.value.number)
        go { it + page }
    }
    override fun back() = go { it.dropLast(1) }

    /** The real date, so that an app left open moves on at midnight. */
    val today = MutableStateFlow(LocalDate.now())
    private val picked = handle.getStateFlow<String?>("date", null)
    override fun goTo(date: LocalDate) { handle["date"] = date.toString().takeIf { date != today.value } }

    val day: StateFlow<Day?> = combine(diary.changes, picked, today) { _, d, t -> d?.let(LocalDate::parse) ?: t }
        .mapLatest { withContext(io) { diary.day(it) } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Trends

    private val span = handle.getStateFlow("span", 30)
    override fun showDays(count: Int) { handle["span"] = count }
    val trends: StateFlow<Trends?> = combine(diary.changes, span, today) { _, n, t -> n to t }.mapLatest { (n, t) ->
        withContext(io) { Trends(n, diary.totals(t.minusDays(n - 1L), t), diary.weights()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val weight: StateFlow<WeighIn?> = diary.changes.mapLatest { withContext(io) { diary.latestWeight() } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Logging

    private val notices = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = notices
    fun noticeShown(n: Notice) { notices.compareAndSet(n, null) }

    private fun save(work: suspend () -> Unit) = viewModelScope.launch {
        try {
            withContext(io) { work() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notices.value = Notice("That could not be saved. Check that the phone has free space.")
        }
    }

    override fun log(items: List<Item>, date: String, meal: Meal, name: String, stay: Boolean) {
        val now = System.currentTimeMillis()
        val entries = items.mapIndexed { i, it -> Entry(date = date, meal = meal, item = it, added = now + i) }
        save {
            diary.putEntries(entries)
            notices.value = Notice("Added $name to ${meal.label.lowercase()}") { save { diary.removeEntries(entries.map { it.id }) } }
        }
        if (!stay) go { emptyList() }
    }

    override fun change(entry: Entry) { save { diary.putEntries(listOf(entry)) }; go { emptyList() } }

    override fun remove(entry: Entry) {
        save {
            diary.removeEntries(listOf(entry.id))
            notices.value = Notice("Removed ${entry.item.food.name}") { save { diary.putEntries(listOf(entry)) } }
        }
        go { emptyList() }
    }

    override fun star(food: Food, on: Boolean) { save { diary.star(food, on) } }
    override fun addWater(date: LocalDate, ml: Double) { save { diary.addWater(date, ml) } }
    override fun putWeight(date: LocalDate, kg: Double) { save { diary.putWeight(date, kg) } }
    override fun removeWeight(date: LocalDate) { save { diary.removeWeight(date) } }
    override fun update(change: (Settings) -> Settings) { save { diary.updateSettings(change = change) } }

    override fun saveFood(food: Food, page: Page.Edit) {
        save { diary.putFood(food) }
        val serving = food.usual(Units(settings.value.units))
        go { it.dropLast(1).filterNot { p -> p is Page.Amount } + Page.Amount(page.date, page.meal, Item(food, serving)) }
    }

    override fun forgetFood(food: Food) {
        save { diary.forgetFood(food.id) }
        go { pages -> pages.filterNot { it is Page.Amount || it is Page.Edit } }
    }

    override fun saveMeal(meal: SavedMeal) { save { diary.putMeal(meal); notices.value = Notice("Saved ${meal.name}. Find it under Meals when you add food.") } }

    override fun removeMeal(meal: SavedMeal) {
        save { diary.removeMeal(meal.id); notices.value = Notice("Deleted ${meal.name}") { save { diary.putMeal(meal) } } }
        back()
    }

    // Finding foods

    private val query = handle.getStateFlow("query", "")
    override fun find(query: String) { handle["query"] = query; if (online.value.query != query) { searching?.cancel(); online.value = Online() } }

    val finds: StateFlow<Finds> = combine(query, diary.changes) { q, _ -> q }.mapLatest { q ->
        withContext(io) {
            val favorites = diary.favorites()
            val starred = favorites.map { it.food.id }.toSet()
            if (q.isBlank()) Finds(q, favorites, diary.recent(), diary.ownFoods(), diary.meals(), starred = starred)
            else {
                val known = FoodSearch.rank(q, diary.allFoods(), 15) { FoodSearch.Title(it.food.name, it.food.brand) }
                val seen = known.map { it.food.id }.toSet()
                Finds(q, known = known, library = calories.library.search(q).filterNot { it.id in seen }, starred = starred)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Finds())

    private val online = MutableStateFlow(Online())
    val packaged: StateFlow<Online> = online
    private var searching: Job? = null

    override fun findOnline() {
        val q = query.value.trim()
        if (q.isEmpty()) return
        searching?.cancel()
        searching = viewModelScope.launch {
            online.value = Online(query.value, busy = true)
            online.value = try {
                val foods = calories.openFoodFacts.search(q, Locale.getDefault().language)
                Online(query.value, foods = foods, message = if (foods.isEmpty()) "No packaged foods match. Try fewer words, or photograph the label." else null)
            } catch (e: IOException) {
                Online(query.value, message = unreachable(e))
            }
        }
    }

    private fun unreachable(e: IOException) =
        if (e is HttpException) "Open Food Facts is busy. Try again in a minute." else "Could not reach Open Food Facts. Check your connection."

    /** Looks for a scanned product among known foods first, then online. */
    override fun barcode(code: String) {
        val add = pages.value.lastOrNull() as? Page.Add ?: return
        viewModelScope.launch {
            val known = withContext(io) { diary.byBarcode(code) }
            online.value = Online(query.value, busy = true)
            val food = known?.food ?: try {
                calories.openFoodFacts.product(code)
            } catch (e: IOException) {
                online.value = Online(query.value)
                open(Page.Edit(add.date, add.meal, barcode = code, note = "${unreachable(e)} You can also add this product yourself: photograph its label or type it in."))
                return@launch
            }
            online.value = Online(query.value)
            if (food == null) open(Page.Edit(add.date, add.meal, barcode = code, note = "Open Food Facts has no calories for this barcode. Photograph the label or type it in, and the next scan will find it."))
            else open(Page.Amount(add.date, add.meal, Item(food, known?.last ?: food.usual(Units(settings.value.units)))))
        }
    }

    // Label photos

    private val labels = MutableStateFlow(Label())
    val label: StateFlow<Label> = labels
    fun newPhoto(): Uri = photos.newPhoto()
    internal var readPhoto: suspend (Uri) -> List<Fragment> = photos::read // Tests supply the text.

    fun readLabel(photo: Uri) {
        val number = labels.value.number + 1
        labels.value = Label(number, photo.toString(), busy = true)
        viewModelScope.launch {
            val reading = try {
                val fragments = readPhoto(photo)
                withContext(Dispatchers.Default) { LabelReader.read(fragments) }
            } catch (_: IOException) {
                null
            }
            if (labels.value.number != number) return@launch // A newer photo took over.
            labels.value = Label(
                number, photo.toString(), reading = reading?.takeUnless { it.empty },
                message = when {
                    reading == null -> "The photo could not be opened. Try taking it again."
                    reading.empty -> "No nutrition facts found. Fill the frame with the label, in good light, and hold the phone flat to it."
                    reading.doubtful -> "Check these closely. The macros do not add up to the calories, so a digit may be wrong."
                    else -> "Read from your photo. Check the numbers against the label before saving."
                },
            )
        }
    }
}
