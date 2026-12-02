package com.plurali.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.plurali.app.data.*
import java.time.LocalDate
import java.time.ZoneId

private fun LocalDate.startMs() = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun LocalDate.endMs() = plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ===================== Histórico de front =====================

@Composable
fun HistoryScreen(nav: NavHostController) {
    val d by Store.data.collectAsState()
    val now = rememberNow()
    var from by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(6).toString()) }
    var to by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var timeline by rememberSaveable { mutableStateOf(true) }
    // Semana mostrada na tabela (começa na segunda).
    var week by rememberSaveable { mutableStateOf(LocalDate.now().with(java.time.DayOfWeek.MONDAY).toString()) }
    var filter by remember { mutableStateOf<Subject?>(null) }
    var pickFilter by remember { mutableStateOf(false) }
    var pickNew by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Pair<FrontEntry, Boolean>?>(null) }
    val fromD = LocalDate.parse(from)
    val toD = LocalDate.parse(to)
    val rangeStart = fromD.startMs()
    val rangeEnd = minOf(toD.endMs(), now)
    val entries = remember(d.fronts, filter, rangeStart, rangeEnd) {
        d.fronts.filter {
            (filter == null || it.subjectId == filter?.id) && it.start < rangeEnd && (it.end ?: now) > rangeStart
        }
    }

    ScreenScaffold(
        "Histórico de front",
        actions = {
            IconButton(onClick = { pickFilter = true }) {
                Icon(Icons.Filled.FilterList, "Filtrar", tint = if (filter != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { timeline = !timeline }) {
                Icon(if (timeline) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.CalendarViewWeek, if (timeline) "Ver em lista" else "Ver tabela da semana")
            }
        },
        fab = { FloatingActionButton(onClick = { pickNew = true }) { Icon(Icons.Filled.Add, "Adicionar registro") } },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (timeline) WeekBar(LocalDate.parse(week)) { week = it.toString() }
            else DateRangeBar(fromD, toD) { a, b -> from = a.toString(); to = b.toString() }
            filter?.let { f ->
                InputChip(
                    selected = true, onClick = { filter = null },
                    label = { Text("Só ${f.name}") },
                    trailingIcon = { Icon(Icons.Filled.Close, "Remover filtro") },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            if (timeline) {
                FrontWeekTable(d, LocalDate.parse(week), filter?.id, now) { edit = it to false }
            } else if (entries.isEmpty()) {
                Box(Modifier.padding(16.dp)) { EmptyHint("Nenhum registro de front neste período.") }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                    historyItems(d, entries, now, "h") { edit = it to false }
                }
            }
        }
    }
    if (pickFilter) SubjectPickerDialog(d, "Filtrar por", includeCustom = true, noneLabel = "Todos", onDismiss = { pickFilter = false }) {
        filter = it; pickFilter = false
    }
    if (pickNew) SubjectPickerDialog(d, "Quem esteve no front?", includeCustom = true, onDismiss = { pickNew = false }) { s ->
        pickNew = false
        if (s != null) {
            val t = System.currentTimeMillis()
            edit = FrontEntry(newId(), s.id, s.custom, t - 3_600_000, t) to true
        }
    }
    edit?.let { (e, isNew) -> EntryEditDialog(d, e, isNew) { edit = null } }
}

private val WEEKDAYS = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
private val MONTHS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

/** Barra da semana: ‹ 30 nov – 6 dez › e "Esta semana". */
@Composable
private fun WeekBar(monday: LocalDate, onChange: (LocalDate) -> Unit) {
    val thisWeek = LocalDate.now().with(java.time.DayOfWeek.MONDAY)
    val sunday = monday.plusDays(6)
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(monday.minusWeeks(1)) }) { Icon(Icons.Filled.ChevronLeft, "Semana anterior") }
        Text(
            "${monday.dayOfMonth} ${MONTHS[monday.monthValue - 1]} – ${sunday.dayOfMonth} ${MONTHS[sunday.monthValue - 1]}" +
                if (sunday.year != LocalDate.now().year) " ${sunday.year}" else "",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(onClick = { onChange(monday.plusWeeks(1)) }, enabled = monday < thisWeek) { Icon(Icons.Filled.ChevronRight, "Próxima semana") }
        if (monday != thisWeek) TextButton(onClick = { onChange(thisWeek) }) { Text("Hoje") }
    }
}

/**
 * Tabela da semana, como um quadro de horários: cada linha é um intervalo do dia
 * (de uma troca de front até a próxima) e cada coluna é um dia; a célula diz quem estava no front.
 */
@Composable
private fun FrontWeekTable(d: AppData, monday: LocalDate, onlyId: String?, now: Long, onClick: (FrontEntry) -> Unit) {
    val today = LocalDate.now()
    val days = (0..6).map { monday.plusDays(it.toLong()) }
    val todayEnd = today.endMs()

    data class Row(val a: Int, val b: Int, val cells: List<List<FrontEntry>>)

    val rows = remember(d.fronts, monday, onlyId, now / 60_000) {
        // Em andamento conta até o fim de hoje (é quem está no front agora); dias futuros ficam vazios.
        fun endOf(e: FrontEntry) = e.end ?: maxOf(todayEnd, now)
        val list = d.fronts.filter { onlyId == null || it.subjectId == onlyId }
        val starts = days.map { it.startMs() }
        val ends = days.map { minOf(it.endMs(), todayEnd) }
        // Fronteiras em minutos desde a meia-noite, juntando as trocas de todos os dias.
        // Tudo em minutos inteiros (sem segundos), para uma troca às 22:43:10 não "vazar" para a linha seguinte.
        val dayLen = days.indices.map { i -> ((ends[i] - starts[i]) / 60_000).toInt().coerceIn(0, 1440) }
        fun minOf(t: Long, i: Int) = Math.floorDiv(t - starts[i], 60_000L).coerceIn(0L, 1440L).toInt()
        val cuts = sortedSetOf(0, 1440)
        days.indices.forEach { i ->
            if (dayLen[i] == 0) return@forEach
            list.forEach { e ->
                val a = minOf(e.start, i); val b = minOf(endOf(e), i).coerceAtMost(dayLen[i])
                if (b > a) { cuts += a; cuts += b }
            }
        }
        val c = cuts.toList()
        val raw = (0 until c.size - 1).map { k ->
            val a = c[k]; val b = c[k + 1]
            Row(a, b, days.indices.map { i ->
                if (a >= dayLen[i]) emptyList()
                else list.filter { e -> minOf(e.start, i) < b && minOf(endOf(e), i) > a }.sortedBy { it.start }
            })
        }
        // Junta linhas seguidas em que todos os dias têm as mesmas pessoas.
        val merged = mutableListOf<Row>()
        raw.forEach { r ->
            val last = merged.lastOrNull()
            if (last != null && last.cells.map { l -> l.map { it.subjectId }.toSet() } == r.cells.map { l -> l.map { it.subjectId }.toSet() })
                merged[merged.size - 1] = last.copy(b = r.b)
            else merged += r
        }
        merged
    }

    fun hhmm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
    val timeW = 64.dp
    val rowH = 56.dp
    val gap = 4.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dayW = maxOf(70.dp, (maxWidth - timeW - 24.dp - gap * 7) / 7)
        val hScroll = rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        // Abre já mostrando o dia de hoje.
        LaunchedEffect(monday) {
            val idx = days.indexOf(today)
            if (idx > 0) hScroll.scrollTo(with(density) { ((dayW + gap) * (idx - 2).coerceAtLeast(0)).roundToPx() })
        }
        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp)) {
            // coluna dos horários
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                Box(Modifier.width(timeW).height(44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Schedule, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                rows.forEach { r ->
                    Column(
                        Modifier.width(timeW).height(rowH).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(hhmm(r.a), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("até ${hhmm(r.b)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
            }
            Spacer(Modifier.width(gap))
            Column(Modifier.horizontalScroll(hScroll), verticalArrangement = Arrangement.spacedBy(gap)) {
                // cabeçalho: dia da semana + número
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    days.forEachIndexed { i, day ->
                        val isToday = day == today
                        Column(
                            Modifier.width(dayW).height(44.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer),
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val fg = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
                            Text(WEEKDAYS[i], style = MaterialTheme.typography.labelMedium, color = fg)
                            Text("%02d/%02d".format(day.dayOfMonth, day.monthValue), style = MaterialTheme.typography.labelSmall, color = fg)
                        }
                    }
                }
                rows.forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        r.cells.forEachIndexed { i, cell ->
                            val future = days[i] > today
                            val subs = cell.map { it.subjectId }.distinct().map { d.subject(it) }
                            val base = Modifier.width(dayW).height(rowH).clip(RoundedCornerShape(10.dp))
                            if (subs.isEmpty()) {
                                Box(base.background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (future) 0.35f else 0.8f)))
                            } else {
                                val c = Color(subs.first()?.color ?: 0xFF9E9E9E)
                                val live = cell.any { it.end == null }
                                Box(
                                    base.background(c.copy(alpha = 0.32f))
                                        .border(if (live && days[i] == today) 2.dp else 0.dp, c, RoundedCornerShape(10.dp))
                                        .clickable { onClick(cell.first()) }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(Modifier.align(Alignment.TopStart).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        subs.take(4).forEach { s -> Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(s?.color ?: 0xFF9E9E9E))) }
                                    }
                                    Text(
                                        subs.joinToString(" + ") { it?.name ?: "(excluído)" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ===================== Análises =====================

@Composable
fun StatsScreen(nav: NavHostController) {
    val d by Store.data.collectAsState()
    val now = rememberNow()
    var from by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(29).toString()) }
    var to by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val modes = listOf("Tempo total", "Vezes", "Manhã", "Tarde", "Noite", "Madrugada")
    val rangeStart = LocalDate.parse(from).startMs()
    val rangeEnd = minOf(LocalDate.parse(to).endMs(), now)

    data class Row3(val sid: String, val dur: Long, val count: Int, val parts: IntArray)

    val rows = remember(d.fronts, rangeStart, rangeEnd, mode) {
        val map = mutableMapOf<String, Row3>()
        d.fronts.forEach { e ->
            val s = maxOf(e.start, rangeStart)
            val en = minOf(e.end ?: now, rangeEnd)
            if (en > s) {
                val r = map.getOrPut(e.subjectId) { Row3(e.subjectId, 0, 0, IntArray(4)) }
                val part = if (e.start >= rangeStart) {
                    when (java.time.Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).hour) {
                        in 6..11 -> 0
                        in 12..17 -> 1
                        in 18..23 -> 2
                        else -> 3
                    }
                } else -1
                if (part >= 0) r.parts[part]++
                map[e.subjectId] = r.copy(dur = r.dur + (en - s), count = r.count + 1)
            }
        }
        map.values.sortedByDescending {
            when (mode) { 0 -> it.dur; 1 -> it.count.toLong(); else -> it.parts[mode - 2].toLong() }
        }.filter { mode < 2 || it.parts[mode - 2] > 0 }
    }
    val periodo = listOf("de manhã", "à tarde", "à noite", "de madrugada")

    ScreenScaffold("Análises") { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            DateRangeBar(LocalDate.parse(from), LocalDate.parse(to)) { a, b -> from = a.toString(); to = b.toString() }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(modes.size) { i -> FilterChip(mode == i, { mode = i }, label = { Text(modes[i]) }) }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (rows.isEmpty()) item { Box(Modifier.padding(16.dp)) { EmptyHint("Sem dados de front neste período.") } }
                items(rows, key = { it.sid }) { r ->
                    val s = d.subject(r.sid)
                    val sub = when (mode) {
                        0 -> "Esteve no front por ${fmtDurationLong(r.dur)}"
                        1 -> "Entrou no front ${r.count} ${if (r.count == 1) "vez" else "vezes"}"
                        else -> {
                            val n = r.parts[mode - 2]
                            "Entrou no front $n ${if (n == 1) "vez" else "vezes"} ${periodo[mode - 2]}"
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { openSubject(nav, s) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SubjectAvatar(s, 52.dp, Modifier.padding(6.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Text(s?.name ?: "(excluído)", style = MaterialTheme.typography.titleMedium)
                            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.width(5.dp).fillMaxHeight().background(Color(s?.color ?: 0xFF9E9E9E)))
                    }
                }
            }
        }
    }
}

/** "31 dias 1 hora", "3 horas 20 minutos" */
fun fmtDurationLong(ms: Long): String {
    val m = maxOf(0L, ms) / 60_000
    val d = m / 1440
    val h = (m % 1440) / 60
    val mm = m % 60
    fun p(n: Long, s: String, pl: String) = "$n ${if (n == 1L) s else pl}"
    return when {
        d > 0 -> p(d, "dia", "dias") + " " + p(h, "hora", "horas")
        h > 0 -> p(h, "hora", "horas") + " " + p(mm, "minuto", "minutos")
        else -> p(mm, "minuto", "minutos")
    }
}
