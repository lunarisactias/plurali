package com.plurali.companion

import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.plurali.shared.*
import com.plurali.app.data.Appearance
import com.plurali.app.data.AppearanceJson
import com.plurali.app.ui.theme.LocalUi
import com.plurali.app.ui.theme.FramedAvatar
import com.plurali.app.ui.theme.Strip
import com.plurali.app.ui.theme.ThemedBackground
import com.plurali.app.ui.theme.isDark
import com.plurali.app.ui.theme.themedCard
import com.plurali.app.LocalExtra
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var openSystem by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CompanionApp.ensure(this)
        enableEdgeToEdge(SystemBarStyle.dark(AColor.TRANSPARENT), SystemBarStyle.dark(AColor.TRANSPARENT))
        openSystem = intent?.getStringExtra("system")
        setContent { CompanionRoot(openSystem) { openSystem = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSystem = intent.getStringExtra("system")
    }
}

// ---------------- tema: o mesmo do Plurali, seguindo quem está no front ----------------

private val Gold: Color @Composable get() = MaterialTheme.colorScheme.primary
private val Bg: Color @Composable get() = MaterialTheme.colorScheme.background
private val Card: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val Field: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
private val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val Pron: Color @Composable get() = MaterialTheme.colorScheme.tertiary

/** Aparência que veio do sistema (a de quem está no front); sem ela, o tema padrão. */
fun Snapshot?.look(): Appearance =
    this?.appearance?.let { runCatching { AppearanceJson.decode(org.json.JSONObject(it)) }.getOrNull() } ?: Appearance()

@Composable
fun CompanionTheme(a: Appearance = Appearance(), content: @Composable () -> Unit) {
    val activity = LocalContext.current as? ComponentActivity
    val dark = a.isDark()
    LaunchedEffect(dark) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
            navigationBarStyle = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
        )
    }
    com.plurali.app.PluraliTheme(a, content)
}

private val ptBR = Locale("pt", "BR")
private val zone: ZoneId get() = ZoneId.systemDefault()
private fun fmtTime(ms: Long) = DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))
private fun fmtDT(ms: Long) = DateTimeFormatter.ofPattern("dd/MM HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))
private fun fmtDur(ms: Long): String {
    val m = maxOf(0, ms) / 60_000
    return when { m >= 1440 -> "${m / 1440}d ${(m % 1440) / 60}h"; m >= 60 -> "${m / 60}h ${m % 60}min"; else -> "${m}min" }
}
private fun ago(ms: Long, now: Long): String = when {
    ms == 0L -> "nunca"
    now - ms < 60_000 -> "agora"
    else -> "há " + fmtDur(now - ms)
}

@Composable
private fun rememberNow(): Long {
    var n by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); n = System.currentTimeMillis() } }
    return n
}

@Composable
private fun Avatar(name: String, color: Long, b64: String?, size: Dp, frame: String? = null) {
    if (frame != null) { FramedAvatar(frame, size, color) { Avatar(name, color, b64, size) }; return }
    val bmp: ImageBitmap? = remember(b64, MediaCache.version) { MediaCache.bitmap(b64)?.asImageBitmap() }
    val ui = LocalUi.current
    val ears = ui.avatarId == "cat" || ui.avatarId == "bunny"
    Box(Modifier.size(size).clip(ui.avatarShape).background(Color(color)), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(name.take(1).uppercase(), color = if (Color(color).luminance() > 0.5f) Color.Black else Color.White, fontWeight = FontWeight.Bold,
            fontSize = (size.value * (if (ears) 0.34f else 0.42f)).sp, modifier = if (ears) Modifier.padding(top = size * 0.24f) else Modifier)
    }
}

/** Cartão com a "meia-lua" colorida, igual ao Plurali/SimplyPlural. */
@Composable
private fun SpCard(color: Long, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    val ui = LocalUi.current
    Row(
        modifier.fillMaxWidth()
            .themedCard(ui, MaterialTheme.colorScheme.surfaceContainer, Color(color), MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.onSurface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = if (ui.strip == Strip.LEFT) 14.dp else 10.dp, end = 10.dp, top = 10.dp + ui.cardTopExtra + (if (ui.strip == Strip.SPOTS) 8.dp else 0.dp), bottom = 10.dp + ui.cardBottomExtra),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
private fun Hint(text: String) = Text(text, color = Muted, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), textAlign = TextAlign.Center)

@Composable
private fun Header(text: String) {
    val mark = LocalUi.current.headerMark
    Text(if (mark.isNotEmpty()) "$mark  $text" else text, color = Gold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
}

// ---------------- raiz ----------------

@Composable
fun CompanionRoot(openSystem: String?, consumed: () -> Unit) {
    val list by Follows.list.collectAsState()
    val ctx = LocalContext.current
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        withContext(Dispatchers.IO) { Poller.fetchAll(ctx, notify = false) }
    }
    var adding by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(Follows.selected) }
    LaunchedEffect(openSystem) { if (openSystem != null) { selected = openSystem; Follows.selected = openSystem; consumed() } }
    val current = list.find { it.id == selected } ?: list.firstOrNull()

    // o app inteiro segue o visual de quem está no front no sistema escolhido
    CompanionTheme(if (adding) Appearance() else current?.snapshot.look()) {
        if (current == null || adding) AddScreen(canCancel = current != null, onCancel = { adding = false }) { inv ->
            selected = inv.shareId; Follows.selected = inv.shareId; adding = false
        } else SystemScreen(current, list, onSelect = { selected = it; Follows.selected = it }, onAdd = { adding = true })
    }
}

// ---------------- adicionar sistema ----------------

@Composable
private fun AddScreen(canCancel: Boolean, onCancel: () -> Unit, onAdded: (Invite) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var paste by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun tryAdd(text: String) {
        val inv = Invite.decode(text)
        if (inv == null) { msg = "Esse código não é um convite do Plurali."; return }
        busy = true; msg = "Conectando…"
        scope.launch {
            val f = withContext(Dispatchers.IO) { Poller.fetch(ctx, Followed(inv), notify = false) }
            busy = false
            when {
                f.revoked -> msg = "Esse convite não está mais ativo. Peça um novo ao sistema."
                f.snapshot == null -> msg = "Não consegui ler: ${f.error ?: "erro desconhecido"}"
                else -> { Follows.add(inv); Follows.replace(f); onAdded(inv) }
            }
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { tryAdd(it) } }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, contentWindowInsets = WindowInsets.safeDrawing) { pad ->
        ThemedBackground(Modifier.fillMaxSize())
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Icon(Icons.Filled.Diversity1, null, Modifier.size(56.dp), tint = Gold)
            Text("Plurali Companion", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Acompanhe um sistema plural: veja quem está no front e receba um aviso quando mudar, " +
                    "além do que o sistema escolher compartilhar com você.",
                textAlign = TextAlign.Center, color = Muted,
            )
            Spacer(Modifier.height(8.dp))
            Button(enabled = !busy, onClick = {
                scan.launch(ScanOptions().setPrompt("Aponte para o QR code do convite").setBeepEnabled(false).setOrientationLocked(false)
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE))
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text("Escanear QR code")
            }
            OutlinedButton(enabled = !busy, onClick = { paste = !paste }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.ContentPaste, null); Spacer(Modifier.width(8.dp)); Text("Colar código do convite")
            }
            if (paste) {
                OutlinedTextField(code, { code = it }, label = { Text("Código (começa com PLURALI1:)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Button(enabled = !busy && code.isNotBlank(), onClick = { tryAdd(code) }) { Text("Adicionar") }
            }
            msg?.let { Text(it, color = if (it.startsWith("Conectando")) Gold else MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
            if (canCancel) TextButton(onClick = onCancel) { Text("Cancelar") }
            Text(
                "Você só vê o que o sistema liberou para você, e ele pode tirar o acesso quando quiser.",
                style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------- tela do sistema ----------------

private data class Section(val key: String, val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SystemScreen(f: Followed, all: List<Followed>, onSelect: (String) -> Unit, onAdd: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    val s = f.snapshot
    var menu by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var person by remember { mutableStateOf<SnapPerson?>(null) }
    val sections = buildList {
        if (s?.front != null) add(Section("front", "Front", Icons.Filled.People))
        if (s?.notices != null) add(Section("notices", "Mural", Icons.Filled.Campaign))
        if (s?.events != null) add(Section("calendar", "Agenda", Icons.Filled.CalendarMonth))
        if (s?.people != null) add(Section("people", "Pessoas", Icons.Filled.Badge))
        if (s?.safety != null || s?.body != null || s?.history != null) add(Section("more", "Mais", Icons.Filled.MoreHoriz))
    }
    var tab by remember(f.id) { mutableStateOf(sections.firstOrNull()?.key ?: "front") }
    if (sections.none { it.key == tab } && sections.isNotEmpty()) tab = sections.first().key

    person?.let { p -> if (s != null) { PersonScreen(s, p) { person = null }; return } }

    fun refresh() {
        refreshing = true
        scope.launch { withContext(Dispatchers.IO) { Poller.fetch(ctx, f, notify = false) }; refreshing = false }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column(Modifier.clickable { menu = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s?.systemName ?: f.invite.systemName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Filled.ArrowDropDown, "Trocar de sistema")
                        }
                        Text("Atualizado ${ago(f.lastFetch, now)}", style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        all.forEach { o ->
                            DropdownMenuItem(text = { Text(o.snapshot?.systemName ?: o.invite.systemName) }, onClick = { onSelect(o.id); menu = false },
                                leadingIcon = { if (o.id == f.id) Icon(Icons.Filled.Check, null) })
                        }
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Acompanhar outro sistema") }, onClick = { menu = false; onAdd() }, leadingIcon = { Icon(Icons.Filled.Add, null) })
                        DropdownMenuItem(text = { Text("Parar de acompanhar este") }, onClick = { menu = false; confirmRemove = true }, leadingIcon = { Icon(Icons.Filled.Delete, null) })
                    }
                },
                actions = {
                    IconButton(enabled = !refreshing, onClick = { refresh() }) {
                        if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.Refresh, "Atualizar")
                    }
                },
                colors = LocalExtra.current.let { ex ->
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = ex.topBar, titleContentColor = ex.barContent, actionIconContentColor = ex.barContent, navigationIconContentColor = ex.barContent,
                    )
                },
            )
        },
        bottomBar = {
            if (sections.size > 1) NavigationBar(containerColor = LocalExtra.current.bottomBar, contentColor = LocalExtra.current.barContent) {
                sections.forEach { sec ->
                    NavigationBarItem(tab == sec.key, { tab = sec.key }, icon = { Icon(sec.icon, null) }, label = { Text(sec.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, indicatorColor = MaterialTheme.colorScheme.secondaryContainer))
                }
            }
        },
    ) { pad ->
        ThemedBackground(Modifier.fillMaxSize())
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (f.revoked) item { Banner("O sistema removeu seu acesso ou gerou um novo convite. Peça um novo QR code se precisar.") }
            f.error?.let { item { Banner("Não consegui atualizar: $it") } }
            if (s != null) item {
                Text("Você acompanha como: ${s.profileName}", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            if (s == null) item { Hint("Carregando…") }
            else if (sections.isEmpty()) item { Hint("O sistema ainda não liberou nada para você ver.") }
            else when (tab) {
                "front" -> frontItems(s, now) { id -> s.people?.find { it.id == id }?.let { person = it } }
                "notices" -> noticeItems(s, now)
                "calendar" -> calendarItems(s, f)
                "people" -> peopleItems(s) { person = it }
                else -> moreItems(s, now, ctx)
            }
            if (s?.canMessage == true && tab == "front") item { SendMessageCard(f) }
        }
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Parar de acompanhar?") },
        text = { Text("Você deixa de receber avisos deste sistema. Para voltar, vai precisar do convite de novo.") },
        confirmButton = { TextButton(onClick = { Follows.remove(f.id); confirmRemove = false }) { Text("Parar", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Banner(text: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x33EF6B6B)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Info, null, tint = Color(0xFFEF6B6B)); Spacer(Modifier.width(8.dp)); Text(text)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.frontItems(s: Snapshot, now: Long, open: (String) -> Unit) {
    val list = s.front.orEmpty()
    item { Header(if (list.size > 1) "No front agora (co-front)" else "No front agora") }
    if (list.isEmpty()) item { Hint("Ninguém registrado no front agora.") }
    items(list.size) { i ->
        val f = list[i]
        val intro = s.people?.find { it.id == f.personId }?.intro.orEmpty()
        val canOpen = f.personId != null && s.people?.any { it.id == f.personId } == true
        SpCard(f.color, onClick = if (canOpen) ({ open(f.personId!!) }) else null) {
            Avatar(f.name, f.color, f.avatar, 56.dp, f.frame)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleMedium)
                if (f.pronouns.isNotBlank()) Text(f.pronouns, color = Pron)
                if (intro.isNotBlank()) Text(intro, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (f.custom) Text("Custom front", style = MaterialTheme.typography.bodySmall, color = Muted)
                Text("Há ${fmtDur(now - f.since)} · desde ${fmtTime(f.since)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                if (f.status.isNotBlank()) Text(f.status, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    item { FrontAlerts() }
}

/** Como chegam os avisos de troca de front: na hora (ntfy) ou conferindo a cada 15 min. */
@Composable
private fun FrontAlerts() {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(2000); tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick
    val active = Push.active(ctx)
    Column(Modifier.padding(top = 12.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (active) "Você recebe uma notificação na hora em que o front muda."
                else "Você recebe uma notificação quando o front muda (o app confere a cada ~15 minutos).",
                style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { open = !open }) { Text(if (open) "Fechar" else if (active) "Ajustar" else "Avisar na hora") }
        }
        if (open) {
            val ui = LocalUi.current
            PushSettings(
                "a troca de front", "o app confere a cada ~15 minutos",
                Modifier.padding(top = 6.dp).fillMaxWidth()
                    .themedCard(ui, MaterialTheme.colorScheme.surfaceContainer, null, MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.onSurface)
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp + ui.cardTopExtra, bottom = 12.dp + ui.cardBottomExtra),
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.noticeItems(s: Snapshot, now: Long) {
    val list = s.notices.orEmpty()
    item { Header("Mural de avisos") }
    if (list.isEmpty()) item { Hint("Nenhum aviso.") }
    items(list.size) { i ->
        val n = list[i]
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(12.dp)).background(Card)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(Color(n.color)))
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (n.pinned) Icon(Icons.Filled.PushPin, null, Modifier.size(14.dp), tint = Gold)
                    if (n.title.isNotBlank()) Text(" " + n.title, style = MaterialTheme.typography.titleSmall)
                }
                if (n.text.isNotBlank()) Text(n.text)
                Text("${n.author} · ${ago(n.time, now)}", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.calendarItems(s: Snapshot, f: Followed) {
    item { CalendarMonth(s, f) }
}

/** Agenda completa: o mês em grade (passado e futuro), os eventos do dia escolhido e, se liberado, "+ Evento". */
@Composable
private fun CalendarMonth(s: Snapshot, f: Followed) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val events = s.events.orEmpty()
    val today = LocalDate.now()
    var month by remember { mutableStateOf(java.time.YearMonth.now()) }
    var sel by remember { mutableStateOf(today) }
    var adding by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<String?>(null) }
    val ui = LocalUi.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .themedCard(ui, MaterialTheme.colorScheme.surfaceContainer, null, MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.onSurface)
                .padding(start = 8.dp, end = 8.dp, top = 6.dp + ui.cardTopExtra, bottom = 10.dp + ui.cardBottomExtra),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Filled.ChevronLeft, "Mês anterior") }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", ptBR)).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Filled.ChevronRight, "Próximo mês") }
            }
            Row {
                listOf("D", "S", "T", "Q", "Q", "S", "S").forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            val first = month.atDay(1)
            val lead = first.dayOfWeek.value % 7 // semana começa no domingo, como no Plurali
            val gridStart = first.minusDays(lead.toLong())
            val weeks = (lead + month.lengthOfMonth() + 6) / 7
            repeat(weeks) { w ->
                Row {
                    repeat(7) { k ->
                        val day = gridStart.plusDays((w * 7 + k).toLong())
                        val inMonth = day.month == month.month
                        val dots = events.filter { it.occursOn(day) }
                        val isSel = day == sel
                        val shape = RoundedCornerShape(10.dp)
                        Column(
                            Modifier.weight(1f).height(48.dp).padding(2.dp).clip(shape)
                                .background(if (isSel) Gold.copy(alpha = 0.28f) else Color.Transparent)
                                .border(if (day == today) 1.5.dp else 0.dp, if (day == today) Gold else Color.Transparent, shape)
                                .clickable { sel = day; if (!inMonth) month = java.time.YearMonth.from(day) },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "${day.dayOfMonth}", style = MaterialTheme.typography.bodyMedium,
                                color = if (inMonth) MaterialTheme.colorScheme.onSurface else Muted.copy(alpha = 0.45f),
                                fontWeight = if (isSel || day == today) FontWeight.Bold else null,
                            )
                            Row(Modifier.height(7.dp).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                dots.take(3).forEach { e -> Box(Modifier.size(5.dp).clip(CircleShape).background(Color(e.color))) }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                (if (sel == today) "Hoje · " else if (sel == today.plusDays(1)) "Amanhã · " else "") +
                    sel.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ptBR)),
                color = Gold, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f),
            )
            if (s.canAddEvents) FilledTonalButton(onClick = { adding = true; sent = null }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Evento")
            }
        }
        sent?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("Erro")) MaterialTheme.colorScheme.error else Muted) }
        val dayEvents = events.filter { it.occursOn(sel) }
            .sortedWith(compareBy({ !it.allDay }, { Instant.ofEpochMilli(it.start).atZone(zone).toLocalTime() }))
        if (dayEvents.isEmpty()) Text("Nada marcado neste dia.", color = Muted, modifier = Modifier.padding(vertical = 8.dp))
        dayEvents.forEach { e ->
            SpCard(e.color) {
                Icon(if (e.id.startsWith("bday-")) Icons.Filled.Cake else Icons.Filled.Event, null, tint = Color(e.color))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (e.allDay) "Dia todo" else fmtTime(e.start) + (e.end?.let { " – " + fmtTime(it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                    )
                    if (e.who.isNotBlank()) Text(e.who, style = MaterialTheme.typography.bodySmall, color = Pron)
                    if (e.description.isNotBlank()) Text(e.description)
                }
            }
        }
    }
    if (adding) AddEventDialog(sel, onDismiss = { adding = false }) { ev ->
        adding = false
        sent = "Enviando…"
        scope.launch {
            val err = withContext(Dispatchers.IO) { Poller.sendEvent(ctx, f, ev) }
            sent = if (err == null) "Enviado ✓ Aparece na agenda assim que o Plurali do sistema receber." else "Erro: $err"
            if (err == null) {
                // dá um tempo para o Plurali receber e reenviar o pacote, e confere
                delay(15_000)
                withContext(Dispatchers.IO) { runCatching { Poller.fetchAll(ctx, notify = false) } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEventDialog(day0: LocalDate, onDismiss: () -> Unit, onSave: (Inbox.NewEvent) -> Unit) {
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(day0) }
    var allDay by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf(java.time.LocalTime.of(12, 0)) }
    var end by remember { mutableStateOf<java.time.LocalTime?>(null) }
    var pickDay by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf<String?>(null) } // "start" | "end"
    val tf = DateTimeFormatter.ofPattern("HH:mm")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo evento na agenda") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("O quê") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { pickDay = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Event, null); Spacer(Modifier.width(8.dp))
                    Text(day.format(DateTimeFormatter.ofPattern("EEE, dd/MM/yyyy", ptBR)))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dia todo", Modifier.weight(1f))
                    Switch(allDay, { allDay = it })
                }
                if (!allDay) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickTime = "start" }, modifier = Modifier.weight(1f)) { Text("Início ${start.format(tf)}") }
                    OutlinedButton(onClick = { pickTime = "end" }, modifier = Modifier.weight(1f)) { Text(end?.let { "Fim ${it.format(tf)}" } ?: "Sem fim") }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Detalhes (opcional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Text("O evento vai para a agenda do sistema com o seu nome.", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val z = java.time.ZoneId.systemDefault()
                val s = if (allDay) day.atStartOfDay(z) else day.atTime(start).atZone(z)
                val e = if (allDay) null else end?.let { t -> day.atTime(t).atZone(z).let { if (t <= start) it.plusDays(1) else it } }
                onSave(Inbox.NewEvent(title.trim(), notes.trim(), s.toInstant().toEpochMilli(), e?.toInstant()?.toEpochMilli(), allDay))
            }) { Text("Adicionar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
    if (pickDay) {
        val st = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDay = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() }
                    pickDay = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDay = false }) { Text("Cancelar") } },
        ) { DatePicker(st) }
    }
    pickTime?.let { which ->
        val init = if (which == "start") start else (end ?: start.plusHours(1))
        val st = rememberTimePickerState(init.hour, init.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = null },
            title = { Text(if (which == "start") "Começa às" else "Termina às") },
            text = { TimePicker(st) },
            confirmButton = {
                TextButton(onClick = {
                    val t = java.time.LocalTime.of(st.hour, st.minute)
                    if (which == "start") start = t else end = t
                    pickTime = null
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (which == "end" && end != null) TextButton(onClick = { end = null; pickTime = null }) { Text("Sem fim") }
                    TextButton(onClick = { pickTime = null }) { Text("Cancelar") }
                }
            },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.peopleItems(s: Snapshot, open: (SnapPerson) -> Unit) {
    val list = s.people.orEmpty()
    item { Header("Pessoas do sistema (${list.size})") }
    if (list.isEmpty()) item { Hint("Nenhum perfil compartilhado.") }
    items(list.size) { i ->
        val p = list[i]
        SpCard(p.color, onClick = { open(p) }) {
            Avatar(p.name, p.color, p.avatar, 52.dp, p.frame)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium)
                if (p.pronouns.isNotBlank()) Text(p.pronouns, color = Pron)
                if (p.role.isNotBlank()) Text(p.role, style = MaterialTheme.typography.bodySmall, color = Muted)
                if (p.intro.isNotBlank()) Text(p.intro, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (s.front?.any { it.personId == p.id } == true) Text("● No front agora", style = MaterialTheme.typography.labelSmall, color = Color(0xFF66BB6A))
            }
            Icon(Icons.Filled.ChevronRight, "Ver perfil", tint = Muted)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.moreItems(s: Snapshot, now: Long, ctx: android.content.Context) {
    s.safety?.let { p ->
        item { Header("Plano de segurança") }
        if (p.info.isNotBlank()) item { Block("Onde estamos e quem somos", p.info) }
        if (p.grounding.isNotBlank()) item { Block("Para acalmar", p.grounding) }
        if (p.steps.isNotBlank()) item { Block("O que fazer numa crise", p.steps) }
        items(p.contacts.size) { i ->
            val c = p.contacts[i]
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.name, fontWeight = FontWeight.Medium); Text(c.phone, color = Gold)
                    if (c.note.isNotBlank()) Text(c.note, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Button(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone.filter { it.isDigit() || it == '+' }))) } }) {
                    Icon(Icons.Filled.Call, null); Spacer(Modifier.width(6.dp)); Text("Ligar")
                }
            }
        }
    }
    s.body?.let { l ->
        item { Header("Dados gerais do corpo") }
        if (l.isEmpty()) item { Hint("Nada preenchido.") }
        items(l.size) { i -> Block(l[i].label, l[i].value) }
    }
    s.history?.let { l ->
        item { Header("Histórico de front (14 dias)") }
        if (l.isEmpty()) item { Hint("Sem registros.") }
        items(l.size) { i ->
            val h = l[i]
            SpCard(h.color) {
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = MaterialTheme.typography.titleSmall)
                    Text("${fmtDT(h.start)} – ${h.end?.let { fmtDT(it) } ?: "agora"} · ${fmtDur((h.end ?: now) - h.start)}",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun Block(title: String, text: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp)) {
        Text(title, color = Pron, style = MaterialTheme.typography.labelLarge)
        Text(text)
    }
}


/** Recado do companion para o sistema (chega no Plurali, com notificação). */
@Composable
private fun SendMessageCard(f: Followed) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val ui = LocalUi.current
    Column(
        Modifier.padding(top = 12.dp).fillMaxWidth()
            .themedCard(ui, MaterialTheme.colorScheme.surfaceContainer, null, MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.onSurface)
            .padding(start = 14.dp, end = 14.dp, top = 14.dp + ui.cardTopExtra, bottom = 14.dp + ui.cardBottomExtra),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.MarkEmailUnread, null, tint = Gold)
            Spacer(Modifier.width(8.dp))
            Text("Mandar recado para o sistema", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedTextField(text, { text = it; msg = null }, placeholder = { Text("Ex.: chego às 19h; estou pensando em vocês") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(msg ?: "Chega no Plurali com uma notificação.", style = MaterialTheme.typography.bodySmall,
                color = if (msg?.startsWith("Erro") == true) MaterialTheme.colorScheme.error else Muted, modifier = Modifier.weight(1f))
            Button(enabled = text.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    val err = withContext(Dispatchers.IO) { Poller.sendMessage(ctx, f, text.trim()) }
                    busy = false
                    if (err == null) { text = ""; msg = "Recado enviado ✓" } else msg = "Erro: $err"
                }
            }) { Text(if (busy) "Enviando…" else "Enviar") }
        }
    }
}
