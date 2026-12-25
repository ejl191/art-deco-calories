package com.ejl191.calories.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.calories.*
import com.ejl191.calories.core.Units
import com.ejl191.calories.core.WeighIn
import java.time.LocalDate

private enum class Tab(val label: String) { TODAY("Today"), TRENDS("Trends"), GOALS("Goals"), SETTINGS("Settings") }

@Composable
fun HomeScreen(
    settings: Settings, units: Units, today: LocalDate, hour: Int, pages: List<Page>, day: Day?, trends: Trends?, weight: WeighIn?,
    finds: Finds, online: Online, label: Label, notice: Notice?, onNoticeShown: (Notice) -> Unit, actions: Actions,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    val page = pages.lastOrNull()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        if (notice != null) {
            val answer = snack.showSnackbar(notice.text, if (notice.undo != null) "Undo" else null, duration = if (notice.undo == null) SnackbarDuration.Long else SnackbarDuration.Short)
            onNoticeShown(notice)
            if (answer == SnackbarResult.ActionPerformed) notice.undo?.invoke()
        }
    }
    BackHandler(page == null && tab != Tab.TODAY) { tab = Tab.TODAY }
    BackHandler(page == null && tab == Tab.TODAY && day != null && day.date != today) { actions.goTo(today) }
    BackHandler(page != null) { actions.back() }
    val kept = rememberSaveableStateHolder()
    val keys = pages.mapIndexed { i, p -> "$i $p" }
    var held by remember { mutableStateOf(keys) }
    LaunchedEffect(keys) { // A page that has closed opens fresh next time.
        (held - keys.toSet()).forEach(kept::removeState)
        held = keys
    }

    Scaffold(
        containerColor = Deco.Ground,
        snackbarHost = {
            SnackbarHost(snack, if (page != null) Modifier.navigationBarsPadding().imePadding() else Modifier) {
                Snackbar(it, shape = MaterialTheme.shapes.extraSmall, containerColor = Deco.Ink, contentColor = Deco.Ground, actionColor = if (Deco.palette.light) Palette.MIDNIGHT.accent else Palette.IVORY.accent)
            }
        },
        bottomBar = {
            if (page == null) TabRow(tab.ordinal, Modifier.navigationBarsPadding(), containerColor = Deco.Ground, contentColor = Deco.Accent) {
                Tab.entries.forEach { t -> Tab(tab == t, { if (tab == t && t == Tab.TODAY) actions.goTo(today); tab = t }, Modifier.height(48.dp)) { Text(t.label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge) } }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            // Each page keeps what was typed while another is on top of it.
            if (page != null) kept.SaveableStateProvider(keys.last()) {
                when (page) {
                    is Page.Add -> AddScreen(page, units, finds, online, actions)
                    is Page.Amount -> AmountScreen(page, units, page.item.food.id in finds.starred, actions)
                    is Page.Edit -> FoodEditor(page, units, label, actions)
                    is Page.Combo -> ComboScreen(page, units, actions)
                }
            } else kept.SaveableStateProvider(tab.name) {
                when (tab) {
                    Tab.TODAY -> if (day != null) TodayScreen(day, today, hour, units, actions) else CircularProgressIndicator(Modifier.align(Alignment.Center))
                    Tab.TRENDS -> if (trends != null) TrendsScreen(trends, settings, today, units, actions) else CircularProgressIndicator(Modifier.align(Alignment.Center))
                    Tab.GOALS -> GoalsScreen(settings, weight, today, units, actions)
                    Tab.SETTINGS -> SettingsScreen(settings, units, actions)
                }
            }
        }
    }
}

/** Back button and title at the top of a page. */
@Composable
fun PageTitle(title: String, detail: String?, onBack: () -> Unit, end: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onBack) { Text("Back") }
        end()
    }
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent, textAlign = TextAlign.Center)
    if (!detail.isNullOrEmpty()) Text(detail, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.Center)
    Ornament(Modifier.padding(top = 10.dp))
}
