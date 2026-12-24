package com.plabx.epanel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plabx.epanel.data.SiteList
import com.plabx.epanel.data.Health
import com.plabx.epanel.data.PairingLink
import com.plabx.epanel.data.Server
import com.plabx.epanel.data.Site
import com.plabx.epanel.data.sslLabel
import com.plabx.epanel.data.sslNeedingAttention
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private sealed interface Screen {
    data object Servers : Screen
    data class Sites(val id: String) : Screen
    data object Add : Screen
}

@Composable
fun App(vm: MainViewModel) {
    EPanelTheme {
        // One server: open its websites straight away. Several: start on the server list.
        var screen by remember { mutableStateOf(vm.servers.singleOrNull()?.let { Screen.Sites(it.id) } ?: Screen.Servers) }
        // Refresh every minute while the app is open.
        LaunchedEffect(Unit) {
            while (true) {
                vm.refreshAll()
                delay(60_000)
            }
        }
        LaunchedEffect(vm.pendingLink) { if (vm.pendingLink != null) screen = Screen.Add }
        val home: () -> Unit = { screen = vm.servers.singleOrNull()?.let { Screen.Sites(it.id) } ?: Screen.Servers }

        when (val s = screen) {
            Screen.Servers -> ServerList(vm, open = { screen = Screen.Sites(it.id) }, add = { screen = Screen.Add })
            is Screen.Sites -> {
                val server = vm.servers.firstOrNull { it.id == s.id }
                if (server == null) LaunchedEffect(s.id) { home() }
                else Websites(vm, server, back = if (vm.servers.size > 1) ({ screen = Screen.Servers }) else null,
                    add = { screen = Screen.Add }, removed = home)
            }
            Screen.Add -> AddServer(vm, back = { vm.pendingLink = null; home() },
                added = { screen = vm.lastAdded?.let { Screen.Sites(it.id) } ?: Screen.Servers })
        }
        val onHome = when (val s = screen) {
            Screen.Servers -> true
            is Screen.Sites -> vm.servers.size <= 1 && vm.servers.any { it.id == s.id }
            Screen.Add -> vm.servers.isEmpty() && vm.pendingLink == null
        }
        if (!onHome) BackHandler { vm.pendingLink = null; home() }
    }
}

/* ------------------------------------------------------------------ servers */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerList(vm: MainViewModel, open: (Server) -> Unit, add: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text("ePanel") }, actions = { TextButton(onClick = add) { Text("Add server") } })
    }) { pad ->
        PullToRefreshBox(isRefreshing = vm.refreshing, onRefresh = { vm.refreshAll() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            if (vm.servers.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No servers yet", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("In ePanel, open Login & keys and make a key under Phone app. Then scan its QR code with this phone's camera, or tap Add server and paste the link.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = add) { Text("Add server") }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                    items(vm.servers, key = { it.id }) { s -> ServerCard(s, vm.loaded[s.id], onClick = { open(s) }) }
                }
            }
        }
    }
}

@Composable
private fun ServerCard(server: Server, l: Loaded?, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(server.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sites = l?.list?.sites
                val down = sites?.count { !it.active } ?: 0
                val ssl = sites?.sslNeedingAttention() ?: 0
                when {
                    l == null -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    l.error != null && sites == null -> StatusText("Unreachable", Health.BAD)
                    down > 0 -> StatusText("$down suspended", Health.IDLE)
                    ssl > 0 -> StatusText("$ssl SSL", Health.WARN)
                    else -> StatusText("All online", Health.OK)
                }
            }
            l?.list?.let { list ->
                Spacer(Modifier.height(6.dp))
                Text(summaryLine(list.sites), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            l?.error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = Health.BAD.color())
            }
        }
    }
}

private fun summaryLine(sites: List<Site>): String {
    val subs = sites.sumOf { it.subs.size }
    val down = sites.count { !it.active }
    val ssl = sites.sslNeedingAttention()
    return "${sites.size} website${if (sites.size == 1) "" else "s"}" +
        (if (subs > 0) " · $subs subdomain${if (subs == 1) "" else "s"}" else "") +
        (if (down > 0) " · $down suspended" else " · all online") +
        (if (ssl > 0) " · $ssl SSL to check" else "")
}

/* ------------------------------------------------------------------ websites */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Websites(vm: MainViewModel, server: Server, back: (() -> Unit)?, add: () -> Unit, removed: () -> Unit) {
    val l = vm.loaded[server.id]
    var group by rememberSaveable { mutableStateOf(SiteList.ALL) }
    // Collapsed group headings in All groups (group ids).
    var closed by rememberSaveable { mutableStateOf(listOf<String>()) }
    // Sort: A to Z, or deployed sites (blue) first. Like the panel's Sort switch.
    var deployedFirst by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            title = {
                Column {
                    Text(server.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    l?.let { Text("updated ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.at))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            navigationIcon = { if (back != null) TextButton(onClick = back) { Text("←", fontSize = 22.sp) } },
            actions = {
                Box {
                    TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 20.sp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Add server") }, onClick = { menu = false; add() })
                        DropdownMenuItem(text = { Text("Remove this server") }, onClick = { menu = false; confirmRemove = true })
                    }
                }
            })
    }) { pad ->
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = {
            refreshing = true
            vm.refresh(server).invokeOnCompletion { refreshing = false }
        }, modifier = Modifier.padding(pad).fillMaxSize()) {
            val list = l?.list
            val all = list?.sites
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxSize()) {
                if (l?.error != null) item { Banner(l.error) }
                if (all == null) {
                    item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { if (l?.error == null) CircularProgressIndicator() } }
                    return@LazyColumn
                }
                // A group removed in the panel since the last look: show All instead.
                if (group != SiteList.ALL && group != SiteList.AZ && list!!.groups.none { it.id == group }) group = SiteList.ALL
                // Same tabs as the panel: All (A to Z), All groups, then each group.
                val tabs = listOf(SiteList.AZ to "All", SiteList.ALL to "All groups") + list!!.groups.map { it.id to it.name }
                item {
                    // Scrolls sideways when the groups don't fit across the screen.
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        items(tabs, key = { it.first }) { (id, name) ->
                            FilterChip(selected = group == id, onClick = { group = id },
                                label = { Text("$name ${list.inGroup(id).size}", maxLines = 1) })
                        }
                    }
                }
                val order = { l: List<Site> -> if (deployedFirst) list.deployedFirst(l) else l }
                val shown = order(list.inGroup(group))
                // In All groups, a heading starts each group, in the panel's order, as on the Websites page; tap one to fold it.
                val grouped = group == SiteList.ALL && list.sections().size > 1
                val allShut = grouped && list.sections().all { it.first.id in closed }
                item {
                    // One tidy toolbar: counts on the left, Sort and Collapse/Expand on the right.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        val subs = shown.sumOf { it.subs.size }
                        Text("${shown.size} site${if (shown.size == 1) "" else "s"} · $subs sub${if (subs == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f))
                        Box {
                            var sortMenu by remember { mutableStateOf(false) }
                            AssistChip(onClick = { sortMenu = true }, label = { Text(if (deployedFirst) "⇅ Deployed first" else "⇅ A to Z", maxLines = 1) })
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                DropdownMenuItem(text = { Text((if (!deployedFirst) "✓ " else "    ") + "A to Z") }, onClick = { deployedFirst = false; sortMenu = false })
                                DropdownMenuItem(text = { Text((if (deployedFirst) "✓ " else "    ") + "Deployed first") }, onClick = { deployedFirst = true; sortMenu = false })
                            }
                        }
                        if (grouped) AssistChip(onClick = { closed = if (allShut) emptyList() else list.groups.map { it.id } },
                            label = { Text(if (allShut) "▸ Expand" else "▾ Collapse", maxLines = 1) })
                    }
                }
                if (shown.isEmpty()) {
                    item { Text(if (group == SiteList.ALL || group == SiteList.AZ) "No websites." else "No websites in ${list.groupName(group)}.", Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                val sections = if (grouped) list.sections().map { (g, s) -> g.id to order(s) } else listOf("" to shown)
                sections.forEach { (gid, sites) ->
                    val shut = gid in closed
                    if (gid.isNotEmpty()) item(key = "h-$gid") {
                        val subs = sites.sumOf { it.subs.size }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { closed = if (shut) closed - gid else closed + gid }
                            .padding(top = 8.dp, bottom = 4.dp, start = 4.dp)) {
                            Text(if (shut) "▸" else "▾", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(18.dp))
                            Text("${list.groupName(gid)} · ${sites.size} website${if (sites.size == 1) "" else "s"} · $subs subdomain${if (subs == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    // Numbered 1, 2, 3…; in All groups each group starts again at 1, as on the Websites page.
                    if (!shut || gid.isEmpty()) itemsIndexed(sites, key = { _, it -> "$gid-${it.domain}" }) { i, it -> SiteCard(it, list.groupName(list.groupOf(it)), i + 1) }
                }
            }
        }
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Remove ${server.name}?") },
        text = { Text("The app forgets this server and its key. Also revoke the key in ePanel (Login & keys > Phone app) so it can't be used again.") },
        confirmButton = { TextButton(onClick = { confirmRemove = false; vm.removeServer(server); removed() }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } })
}

private val SiteBlue = Color(0xFF3B82F6)
private val SiteOrange = Color(0xFFF59E0B)

/** Worst of the website's state, its SSL and its subdomains' SSL: the colour of its dot. */
private fun siteHealth(site: Site): Health {
    if (!site.active) return Health.BAD
    val all = listOf(sslLabel(site.ssl).second) + site.subs.map { sslLabel(it.ssl).second }
    return when { Health.BAD in all -> Health.BAD; Health.WARN in all -> Health.WARN; else -> Health.OK }
}

/** One line per website; tap it for status, SSL and its subdomains. */
@Composable
private fun SiteCard(site: Site, groupName: String, number: Int) {
    val uri = LocalUriHandler.current
    var open by rememberSaveable(site.domain) { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)) {
            // Collapsed: just the domain (its dot is the worst of status and SSL). Tap for status, SSL and subdomains.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Text("$number", style = MaterialTheme.typography.bodySmall, color = muted, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(24.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(siteHealth(site).color()))
                Spacer(Modifier.width(10.dp))
                Text(site.domain, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                site.content?.let { live ->
                    // Blue: a website is uploaded. Orange: only the starting index.html (a placeholder).
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(50)).background(if (live) SiteBlue else SiteOrange)
                        .semantics { contentDescription = if (live) "Deployed" else "Free, placeholder only" })
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (open) "▴" else "▾", color = muted, modifier = Modifier.padding(end = 8.dp))
            }
            if (open) {
                HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 4.dp, end = 8.dp))
                Detail("Status") { if (site.active) StatusText("online", Health.OK) else StatusText("suspended", Health.BAD) }
                Detail("SSL") { SslText(site.ssl) }
                site.content?.let { live -> Detail("Site") { Text(if (live) "deployed" else "free (placeholder only)", style = MaterialTheme.typography.bodyMedium, color = if (live) SiteBlue else SiteOrange) } }
                Detail("Group") { Text(groupName, style = MaterialTheme.typography.bodyMedium) }
                Detail("Website") { TextButton(onClick = { uri.openUri("https://${site.domain}") }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Visit https://${site.domain} ↗", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                if (site.subs.isNotEmpty()) {
                    Text("Subdomains", style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.padding(top = 6.dp))
                    site.subs.forEach { u ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("└", color = muted)
                            Spacer(Modifier.width(6.dp))
                            Text(u.host, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            SslText(u.ssl)
                            TextButton(onClick = { uri.openUri("https://${u.host}") }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("↗", fontSize = 16.sp) }
                        }
                    }
                    if (!site.active) Text("Subdomains are offline with their website.", style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(32.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        value()
    }
}

/** A state as coloured words: green when fine, amber when waiting, red when wrong. */
@Composable
private fun StatusText(text: String, h: Health) {
    Text(text, color = h.color(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

@Composable
private fun SslText(status: String) { val (word, h) = sslLabel(status); StatusText(word, h) }

@Composable
private fun Banner(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Health.BAD.color().copy(alpha = 0.15f))) {
        Text(text, Modifier.padding(12.dp).fillMaxWidth(), color = MaterialTheme.colorScheme.onSurface)
    }
}

/* ------------------------------------------------------------------ add a server */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddServer(vm: MainViewModel, back: () -> Unit, added: () -> Unit) {
    var link by rememberSaveable { mutableStateOf(vm.pendingLink ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val clip = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val fromCamera = vm.pendingLink != null
    Scaffold(topBar = {
        TopAppBar(title = { Text("Add server") }, navigationIcon = { if (vm.servers.isNotEmpty() || fromCamera) TextButton(onClick = back) { Text("←", fontSize = 22.sp) } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (fromCamera) {
                // From the camera: show where the key goes, not the key itself.
                val p = remember(link) { runCatching { PairingLink.parse(link) }.getOrNull() }
                Text("Add this server from the QR code you scanned?", style = MaterialTheme.typography.titleMedium)
                if (p != null) {
                    Text(p.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(p.url, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("The QR code is not a pairing link from ePanel.", color = Health.BAD.color())
                }
            } else {
                Text("1. In ePanel, open Login & keys. Under Phone app, type a name for this phone and tap Make key.")
                Text("2. Scan the QR code with this phone's camera app: it opens here. Or copy the pairing link and paste it below.")
                OutlinedTextField(value = link, onValueChange = { link = it; error = null }, label = { Text("Pairing link") },
                    placeholder = { Text("epanel://pair?…") }, singleLine = false, maxLines = 4,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!fromCamera) OutlinedButton(onClick = {
                    scope.launch {
                        clip.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { link = it.toString().trim(); error = null }
                    }
                }) { Text("Paste") }
                Button(enabled = !busy && link.isNotBlank(), onClick = {
                    busy = true; error = null
                    vm.addServer(link) { e -> busy = false; if (e == null) added() else error = e }
                }) { Text(if (busy) "Checking…" else "Add server") }
            }
            error?.let { Text(it, color = Health.BAD.color()) }
            Text("The key can only read the websites list. It can't change anything or see files, passwords or settings.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
