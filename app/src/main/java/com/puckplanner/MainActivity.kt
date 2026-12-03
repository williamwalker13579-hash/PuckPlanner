package com.puckplanner

import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Navy = Color(0xFF101C2B)
private val Panel = Color(0xFF1B2B3D)
private val Panel2 = Color(0xFF26394D)
private val Ice = Color(0xFFEAF1F7)
private val Muted = Color(0xFF9DB0C3)
private val Green = Color(0xFF23A47A)
private val Gold = Color(0xFFE0A33A)
private val SkipRed = Color(0xFFE04444)
private const val SKIP = "SKIP"
private const val ASSISTS = "ASSISTS"
private const val LINES = "LINE COMBOS"
private const val GOALS = "GOALS"

private val NHL_TEAMS = listOf(
    "ANA" to "Anaheim Ducks", "BOS" to "Boston Bruins", "BUF" to "Buffalo Sabres",
    "CGY" to "Calgary Flames", "CAR" to "Carolina Hurricanes", "CHI" to "Chicago Blackhawks",
    "COL" to "Colorado Avalanche", "CBJ" to "Columbus Blue Jackets", "DAL" to "Dallas Stars",
    "DET" to "Detroit Red Wings", "EDM" to "Edmonton Oilers", "FLA" to "Florida Panthers",
    "LAK" to "Los Angeles Kings", "MIN" to "Minnesota Wild", "MTL" to "Montreal Canadiens",
    "NSH" to "Nashville Predators", "NJD" to "New Jersey Devils", "NYI" to "New York Islanders",
    "NYR" to "New York Rangers", "OTT" to "Ottawa Senators", "PHI" to "Philadelphia Flyers",
    "PIT" to "Pittsburgh Penguins", "SJS" to "San Jose Sharks", "SEA" to "Seattle Kraken",
    "STL" to "St. Louis Blues", "TBL" to "Tampa Bay Lightning", "TOR" to "Toronto Maple Leafs",
    "UTA" to "Utah Mammoth", "VAN" to "Vancouver Canucks", "VGK" to "Vegas Golden Knights",
    "WSH" to "Washington Capitals", "WPG" to "Winnipeg Jets"
)
private val CATEGORIES = listOf(ASSISTS to "Assists", LINES to "Lines", GOALS to "Goals")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PuckPlannerApp(applicationContext) }
    }
}

data class Game(
    val id: String,
    val away: String,
    val home: String,
    val startUtc: String,
    val state: String
)

private data class SkippedTeam(
    val gameId: String,
    val team: String,
    val opponent: String,
    val isAway: Boolean
)

private class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("puck_planner", Context.MODE_PRIVATE)

    fun teamClassifications(gameId: String, team: String): Set<String> {
        val key = teamKey(gameId, team)
        if (prefs.contains(key)) return prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()
        return prefs.getStringSet("game_$gameId", emptySet())?.toSet() ?: emptySet()
    }

    fun setTeamClassifications(gameId: String, team: String, values: Set<String>) {
        val key = teamKey(gameId, team)
        prefs.edit().apply {
            if (values.isEmpty()) remove(key) else putStringSet(key, values.toSet())
        }.apply()
    }

    private fun teamKey(gameId: String, team: String) = "team_${gameId}_${team}"

    fun profit(date: String): String = prefs.getString("profit_$date", "") ?: ""
    fun setProfit(date: String, value: String) { prefs.edit().putString("profit_$date", value).apply() }

    fun detailAmount(kind: String, item: String, date: String): String =
        prefs.getString("detail_${kind}_${item}_$date", "") ?: ""

    fun setDetailAmount(kind: String, item: String, date: String, value: String) {
        val key = "detail_${kind}_${item}_$date"
        prefs.edit().apply {
            if (value.isBlank()) remove(key) else putString(key, value)
        }.apply()
    }

    fun allProfitEntries(): Map<String, Double> = prefs.all.mapNotNull { (key, value) ->
        if (key.startsWith("profit_")) {
            val amount = (value as? String)?.toDoubleOrNull()
            if (amount != null) key.removePrefix("profit_") to amount else null
        } else null
    }.toMap()

    fun allDetailEntries(kind: String, item: String): Map<String, Double> {
        val prefix = "detail_${kind}_${item}_"
        return prefs.all.mapNotNull { (key, value) ->
            if (key.startsWith(prefix)) {
                val amount = (value as? String)?.toDoubleOrNull()
                if (amount != null) key.removePrefix(prefix) to amount else null
            } else null
        }.toMap()
    }

    fun allRecordedDates(): Set<String> {
        val dates = mutableSetOf<String>()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith("profit_") && (value as? String)?.toDoubleOrNull() != null) {
                dates.add(key.removePrefix("profit_"))
            } else if (key.startsWith("detail_")) {
                val date = key.substringAfterLast("_")
                if ((value as? String)?.toDoubleOrNull() != null) dates.add(date)
            }
        }
        return dates
    }
}

@Composable
private fun PuckPlannerApp(context: Context) {
    val store = remember { LocalStore(context) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var games by remember { mutableStateOf<List<Game>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var classificationsVersion by remember { mutableIntStateOf(0) }
    var profitVersion by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun loadSchedule() {
        scope.launch {
            loading = true
            error = null
            try {
                games = withContext(Dispatchers.IO) { fetchGames(selectedDate) }
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load the NHL schedule."
                games = emptyList()
            } finally { loading = false }
        }
    }

    LaunchedEffect(selectedDate, refreshKey) { loadSchedule() }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Green, secondary = Gold, background = Navy, surface = Panel,
            onPrimary = Color.White, onBackground = Ice, onSurface = Ice
        )
    ) {
        Scaffold(
            containerColor = Navy,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.SportsHockey, contentDescription = null) },
                        label = { Text("Schedule") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.ShowChart, contentDescription = null) },
                        label = { Text("Profit / Loss") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.SportsHockey, contentDescription = null) },
                        label = { Text("Goalies") })
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("PUCK PLANNER", color = Ice, fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                        Text("YOUR DAILY NHL GAME BOARD", color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp)
                    }
                    Icon(Icons.Default.SportsHockey, contentDescription = null, tint = Green, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(18.dp))
                when (selectedTab) {
                    0 -> ScheduleScreen(
                        date = selectedDate, onDateChange = { selectedDate = it }, games = games,
                        loading = loading, error = error, onRefresh = { refreshKey++ }, store = store,
                        onClassificationChanged = { classificationsVersion++ }, version = classificationsVersion
                    )
                    1 -> key(profitVersion) {
                        ProfitScreen(date = selectedDate, onDateChange = { selectedDate = it }, store = store,
                            onSaved = { profitVersion++ })
                    }
                    else -> StartingGoaliesScreen()
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StartingGoaliesScreen() {
    val context = LocalContext.current
    var pageView by remember { mutableStateOf<WebView?>(null) }
    var loadingPage by remember { mutableStateOf(true) }
    var pageStatus by remember { mutableStateOf("Loading Daily Faceoff…") }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PROJECTED STARTING GOALIES", color = Ice, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = .8.sp)
                Text("Daily Faceoff • live projection board", color = Muted, fontSize = 10.sp)
            }
            IconButton(onClick = {
                pageStatus = "Refreshing Daily Faceoff…"
                loadingPage = true
                pageView?.reload()
            }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh goalies", tint = Green)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loadingPage) {
                CircularProgressIndicator(color = Green, modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(7.dp))
            }
            Text(pageStatus, color = Muted, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text("Auto-refresh: 5 min", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.dailyfaceoff.com/starting-goalies"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                pageStatus = "Couldn't open your browser."
            }
        }, modifier = Modifier.align(Alignment.End)) {
            Text("OPEN IN BROWSER", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.rgb(16, 28, 43))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.safeBrowsingEnabled = true
                        // Use a regular mobile Chrome identity instead of Android WebView's
                        // default "wv" user agent, which some modern sites handle poorly.
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                if (newProgress >= 100) {
                                    loadingPage = false
                                    pageStatus = "Updated " +
                                        LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                                }
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                loadingPage = true
                                pageStatus = "Loading Daily Faceoff…"
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                loadingPage = false
                                pageStatus = "Last refreshed at " +
                                    LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: android.webkit.WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loadingPage = false
                                    pageStatus = "Daily Faceoff couldn't load here. Try Open in Browser."
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: android.webkit.WebResourceResponse?
                            ) {
                                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 200) >= 400) {
                                    loadingPage = false
                                    pageStatus = "Daily Faceoff returned an error. Try Open in Browser."
                                }
                            }
                        }
                        pageView = this
                        loadUrl("https://www.dailyfaceoff.com/starting-goalies")
                    }
                }
            )
        }
    }

    // A stalled embedded page should not leave a spinner running forever.
    LaunchedEffect(pageView, loadingPage) {
        if (pageView != null && loadingPage) {
            delay(25_000L)
            if (loadingPage) {
                loadingPage = false
                pageStatus = "Daily Faceoff is taking too long to load. Try Open in Browser."
            }
        }
    }

    LaunchedEffect(pageView) {
        val view = pageView ?: return@LaunchedEffect
        while (true) {
            delay(5 * 60 * 1000L)
            loadingPage = true
            pageStatus = "Checking for goalie changes…"
            view.reload()
        }
    }

    DisposableEffect(pageView) {
        onDispose {
            pageView?.stopLoading()
            pageView?.destroy()
        }
    }
}

@Composable
private fun ScheduleScreen(
    date: LocalDate, onDateChange: (LocalDate) -> Unit, games: List<Game>, loading: Boolean,
    error: String?, onRefresh: () -> Unit, store: LocalStore, onClassificationChanged: () -> Unit, version: Int
) {
    val activeGames = games.filter { game ->
        SKIP !in store.teamClassifications(game.id, game.away) || SKIP !in store.teamClassifications(game.id, game.home)
    }
    val skippedTeams = games.flatMap { game ->
        buildList {
            if (SKIP in store.teamClassifications(game.id, game.away)) add(SkippedTeam(game.id, game.away, game.home, true))
            if (SKIP in store.teamClassifications(game.id, game.home)) add(SkippedTeam(game.id, game.home, game.away, false))
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onDateChange(date.minusDays(1)) }) { Text("‹", color = Ice, fontSize = 30.sp) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.format(DateTimeFormatter.ofPattern("EEEE", Locale.US)).uppercase(), color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Text(date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)), color = Ice, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { onDateChange(date.plusDays(1)) }) { Text("›", color = Ice, fontSize = 30.sp) }
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Green) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            LegendChip("SKIP", SkipRed); LegendChip("ASSISTS", Green); LegendChip("LINES", Gold)
        }
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
            error != null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Schedule unavailable", color = Ice, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp)); Text(error, color = Muted, fontSize = 12.sp)
                    TextButton(onClick = onRefresh) { Text("Try again", color = Green) }
                }
            }
            games.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("No NHL games scheduled for this date.", color = Muted) }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                item { Text("${activeGames.size} ACTIVE GAMES", color = Muted, fontSize = 11.sp, letterSpacing = 1.4.sp) }
                if (activeGames.isEmpty()) item { Text("All teams have been skipped.", color = Muted, fontSize = 12.sp) }
                items(activeGames, key = { "active_${it.id}" }) { game ->
                    key(version) { GameCard(game, store, onClassificationChanged, showOnlyActiveTeams = true) }
                }
                if (skippedTeams.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("SKIPPED GAMES", color = SkipRed, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.3.sp)
                            Spacer(Modifier.width(8.dp)); Text("${skippedTeams.size}", color = Muted, fontSize = 11.sp)
                        }
                    }
                    items(skippedTeams, key = { "skip_${it.gameId}_${it.team}" }) { skipped ->
                        SkippedTeamCard(skipped, store, onClassificationChanged)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendChip(label: String, color: Color) {
    Surface(color = Panel2, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(color, RoundedCornerShape(50)))
            Spacer(Modifier.width(5.dp))
            Text(label, color = Ice, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TeamLogo(abbrev: String, size: Int = 42) {
    val context = LocalContext.current
    val request = remember(abbrev) {
        ImageRequest.Builder(context)
            .data("https://assets.nhle.com/logos/nhl/svg/${abbrev}_light.svg")
            .decoderFactory(SvgDecoder.Factory())
            .crossfade(true)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = "${abbrev} logo",
        contentScale = ContentScale.Fit,
        modifier = Modifier.size(size.dp)
    )
}

@Composable
private fun TeamLogoBadge(abbrev: String, badgeSize: Int = 48) {
    Surface(
        color = Panel2,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.size(badgeSize.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            TeamLogo(abbrev, (badgeSize - 12).coerceAtLeast(24))
        }
    }
}

@Composable
private fun GameCard(game: Game, store: LocalStore, onChanged: () -> Unit, showOnlyActiveTeams: Boolean) {
    val timeText = remember(game.startUtc) {
        try { OffsetDateTime.parse(game.startUtc).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US)) }
        catch (_: Exception) { "Time TBD" }
    }
    val awayStatus = store.teamClassifications(game.id, game.away)
    val homeStatus = store.teamClassifications(game.id, game.home)
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamLogoBadge(game.away, 56)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${game.away}  @  ${game.home}", color = Ice, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("$timeText  •  ${game.state.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }}", color = Muted, fontSize = 11.sp)
                }
                Spacer(Modifier.width(10.dp))
                TeamLogoBadge(game.home, 56)
            }
            Spacer(Modifier.height(10.dp))
            if (!showOnlyActiveTeams || SKIP !in awayStatus) TeamClassificationRow(game.id, game.away, "vs ${game.home}", store, onChanged)
            if (!showOnlyActiveTeams || SKIP !in homeStatus) {
                if (!showOnlyActiveTeams || SKIP !in awayStatus) Spacer(Modifier.height(9.dp))
                TeamClassificationRow(game.id, game.home, "vs ${game.away}", store, onChanged)
            }
        }
    }
}

@Composable
private fun TeamClassificationRow(gameId: String, team: String, opponentLabel: String, store: LocalStore, onChanged: () -> Unit) {
    var selected by remember(gameId, team) { mutableStateOf(store.teamClassifications(gameId, team)) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeamLogoBadge(team, 42); Spacer(Modifier.width(10.dp))
            Text(team, color = Ice, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.width(7.dp)); Text(opponentLabel, color = Muted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            ClassificationButton("SKIP", SKIP, SkipRed, selected, Modifier.weight(1f)) {
                updateClassification(SKIP, selected) { next -> selected = next; store.setTeamClassifications(gameId, team, next); onChanged() }
            }
            ClassificationButton("ASSISTS", ASSISTS, Green, selected, Modifier.weight(1f)) {
                updateClassification(ASSISTS, selected) { next -> selected = next; store.setTeamClassifications(gameId, team, next); onChanged() }
            }
            ClassificationButton("LINES", LINES, Gold, selected, Modifier.weight(1f)) {
                updateClassification(LINES, selected) { next -> selected = next; store.setTeamClassifications(gameId, team, next); onChanged() }
            }
        }
    }
}

@Composable
private fun SkippedTeamCard(skipped: SkippedTeam, store: LocalStore, onChanged: () -> Unit) {
    var selected by remember(skipped.gameId, skipped.team) { mutableStateOf(store.teamClassifications(skipped.gameId, skipped.team)) }
    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamLogoBadge(skipped.team, 48)
                Column(Modifier.weight(1f)) {
                    Text(skipped.team, color = Ice, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("vs ${skipped.opponent}", color = Muted, fontSize = 10.sp)
                }
                Surface(color = SkipRed.copy(alpha = .18f), shape = RoundedCornerShape(50)) {
                    Text("SKIPPED", color = SkipRed, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                ClassificationButton("UNSKIP", SKIP, SkipRed, selected, Modifier.weight(1f)) {
                    selected = emptySet(); store.setTeamClassifications(skipped.gameId, skipped.team, emptySet()); onChanged()
                }
                ClassificationButton("ASSISTS", ASSISTS, Green, selected, Modifier.weight(1f)) {
                    updateClassification(ASSISTS, selected) { next -> selected = next; store.setTeamClassifications(skipped.gameId, skipped.team, next); onChanged() }
                }
                ClassificationButton("LINES", LINES, Gold, selected, Modifier.weight(1f)) {
                    updateClassification(LINES, selected) { next -> selected = next; store.setTeamClassifications(skipped.gameId, skipped.team, next); onChanged() }
                }
            }
        }
    }
}

private fun updateClassification(value: String, current: Set<String>, update: (Set<String>) -> Unit) {
    val next = if (value in current) current - value else if (value == SKIP) setOf(SKIP) else (current - SKIP) + value
    update(next)
}

@Composable
private fun ClassificationButton(label: String, value: String, color: Color, selected: Set<String>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val active = value in selected
    Surface(modifier = modifier.height(36.dp).clickable(onClick = onClick), color = if (active) color else Panel2,
        shape = RoundedCornerShape(8.dp), border = if (active) null else BorderStroke(1.dp, color.copy(alpha = .65f))) {
        Box(contentAlignment = Alignment.Center) { Text(label, color = if (active) Navy else Ice, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold) }
    }
}

@Composable
private fun ProfitScreen(date: LocalDate, onDateChange: (LocalDate) -> Unit, store: LocalStore, onSaved: () -> Unit) {
    var amount by remember(date) { mutableStateOf(store.profit(date.toString())) }
    var editText by remember(date) { mutableStateOf(amount) }
    var expandedTeams by remember { mutableStateOf(false) }
    var expandedCategories by remember { mutableStateOf(false) }
    var expandedHistory by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    val entries = remember(date, amount, refresh) { store.allProfitEntries() }
    val total = entries.values.sum()
    val monthTotal = entries.filterKeys { it.startsWith(date.toString().take(7)) }.values.sum()
    val yearTotal = entries.filterKeys { it.startsWith(date.year.toString()) }.values.sum()
    val history = remember(date, amount, refresh) { store.allRecordedDates().sortedDescending() }

    Column(Modifier.fillMaxSize()) {
        Text("PROFIT & LOSS", color = Ice, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text("DAILY RESULTS AND PERFORMANCE BREAKDOWNS", color = Muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onDateChange(date.minusDays(1)) }) { Text("‹", color = Ice, fontSize = 30.sp) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SELECTED DAY", color = Muted, fontSize = 10.sp)
                Text(date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)), color = Ice, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            IconButton(onClick = { onDateChange(date.plusDays(1)) }) { Text("›", color = Ice, fontSize = 30.sp) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("OVERALL DAILY PROFIT / LOSS", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                        Text(formatMoney(amount.toDoubleOrNull() ?: 0.0), color = pnlColor(amount.toDoubleOrNull() ?: 0.0), fontSize = 30.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = editText, onValueChange = { editText = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Daily net amount ($)") }, placeholder = { Text("e.g. 42.50 or -18.00") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ice, unfocusedTextColor = Ice,
                                focusedBorderColor = Green, unfocusedBorderColor = Muted, focusedLabelColor = Green,
                                unfocusedLabelColor = Muted, cursorColor = Green))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val clean = editText.trim()
                                if (clean.isEmpty() || clean.toDoubleOrNull() != null) {
                                    store.setProfit(date.toString(), clean); amount = clean; refresh++; onSaved()
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = Green), modifier = Modifier.weight(1f)) {
                                Text("Save overall", color = Navy, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = {
                                editText = ""; amount = ""; store.setProfit(date.toString(), ""); refresh++; onSaved()
                            }, modifier = Modifier.weight(1f)) { Text("Clear", color = Ice) }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryTile("ALL TIME", total, Modifier.weight(1f))
                    SummaryTile("THIS MONTH", monthTotal, Modifier.weight(1f))
                    SummaryTile("THIS YEAR", yearTotal, Modifier.weight(1f))
                }
            }
            item {
                ExpandableHeader("TEAM RESULTS", expandedTeams, onClick = { expandedTeams = !expandedTeams },
                    subtitle = "Set each team's result for this date")
            }
            if (expandedTeams) {
                items(NHL_TEAMS, key = { "team_pnl_${it.first}" }) { (abbr, name) ->
                    AmountEditor(
                        title = name, subtitle = abbr, logo = abbr,
                        value = store.detailAmount("team", abbr, date.toString()),
                        total = store.allDetailEntries("team", abbr).values.sum(),
                        color = Green,
                        onSave = { value -> store.setDetailAmount("team", abbr, date.toString(), value); refresh++ }
                    )
                }
            }
            item {
                ExpandableHeader("CATEGORY RESULTS", expandedCategories, onClick = { expandedCategories = !expandedCategories },
                    subtitle = "Assists, Lines, and Goals")
            }
            if (expandedCategories) {
                items(CATEGORIES, key = { "category_pnl_${it.first}" }) { (key, label) ->
                    val tint = when (key) { ASSISTS -> Green; LINES -> Gold; else -> Color(0xFF58A6D8) }
                    AmountEditor(title = label, subtitle = "Running total: ${formatMoney(store.allDetailEntries("category", key).values.sum())}",
                        value = store.detailAmount("category", key, date.toString()), total = store.allDetailEntries("category", key).values.sum(),
                        color = tint, onSave = { value -> store.setDetailAmount("category", key, date.toString(), value); refresh++ })
                }
            }
            item {
                ExpandableHeader("DAILY HISTORY", expandedHistory, onClick = { expandedHistory = !expandedHistory },
                    subtitle = "${history.size} days with saved results")
            }
            if (expandedHistory) {
                if (history.isEmpty()) {
                    item { Text("Your saved daily results will appear here.", color = Muted, fontSize = 12.sp) }
                } else {
                    items(history, key = { "history_$it" }) { day ->
                        val overall = store.profit(day).toDoubleOrNull()
                        val teamSum = NHL_TEAMS.sumOf { store.detailAmount("team", it.first, day).toDoubleOrNull() ?: 0.0 }
                        val categorySum = CATEGORIES.sumOf { store.detailAmount("category", it.first, day).toDoubleOrNull() ?: 0.0 }
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable {
                            onDateChange(LocalDate.parse(day))
                        }) {
                            Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(LocalDate.parse(day).format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)),
                                        color = Ice, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text(formatMoney(overall ?: (teamSum + categorySum)), color = pnlColor(overall ?: (teamSum + categorySum)),
                                        fontWeight = FontWeight.Bold)
                                }
                                Text("Teams: ${formatMoney(teamSum)}   •   Categories: ${formatMoney(categorySum)}",
                                    color = Muted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableHeader(title: String, expanded: Boolean, onClick: () -> Unit, subtitle: String) {
    Surface(color = Panel2, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Ice, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = .8.sp)
                Text(subtitle, color = Muted, fontSize = 10.sp)
            }
            Text(if (expanded) "−" else "+", color = Green, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AmountEditor(
    title: String, subtitle: String, value: String, total: Double, color: Color,
    onSave: (String) -> Unit, logo: String? = null
) {
    var input by remember(title, value) { mutableStateOf(value) }
    Surface(color = Panel, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (logo != null) {
                TeamLogoBadge(logo, 46); Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = Ice, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Muted, fontSize = 9.sp)
                Text("All-time: ${formatMoney(total)}", color = pnlColor(total), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.width(116.dp),
                    label = { Text("Daily $", fontSize = 9.sp) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ice, unfocusedTextColor = Ice,
                        focusedBorderColor = color, unfocusedBorderColor = Muted, focusedLabelColor = color,
                        unfocusedLabelColor = Muted, cursorColor = color))
                TextButton(onClick = { if (input.isBlank() || input.toDoubleOrNull() != null) onSave(input.trim()) }) {
                    Text("Save", color = color, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(label: String, value: Double, modifier: Modifier = Modifier) {
    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(Modifier.padding(10.dp)) {
            Text(label, color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(formatMoney(value), color = pnlColor(value), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun pnlColor(value: Double) = when {
    value > 0 -> Green
    value < 0 -> SkipRed
    else -> Ice
}

private fun formatMoney(value: Double): String {
    val sign = if (value > 0) "+" else if (value < 0) "−" else ""
    return sign + "$" + String.format(Locale.US, "%.2f", kotlin.math.abs(value))
}

private fun fetchGames(date: LocalDate): List<Game> {
    val url = URL("https://api-web.nhle.com/v1/schedule/$date")
    val connection = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"; connectTimeout = 15000; readTimeout = 15000
        setRequestProperty("User-Agent", "PuckPlanner-Android/1.0")
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) throw IllegalStateException("NHL schedule service returned HTTP $code.")
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val root = JSONObject(body)
        val weeks = root.optJSONArray("gameWeek") ?: JSONArray()
        for (i in 0 until weeks.length()) {
            val day = weeks.optJSONObject(i) ?: continue
            if (day.optString("date") != date.toString()) continue
            val dayGames = day.optJSONArray("games") ?: JSONArray()
            val result = mutableListOf<Game>()
            for (j in 0 until dayGames.length()) {
                val gameJson = dayGames.optJSONObject(j) ?: continue
                val away = gameJson.optJSONObject("awayTeam") ?: JSONObject()
                val home = gameJson.optJSONObject("homeTeam") ?: JSONObject()
                result += Game(
                    id = gameJson.optString("id", "${date}_$j"),
                    away = away.optString("abbrev", "AWAY"), home = home.optString("abbrev", "HOME"),
                    startUtc = gameJson.optString("startTimeUTC", ""), state = gameJson.optString("gameState", "SCHEDULED")
                )
            }
            return result
        }
        return emptyList()
    } finally { connection.disconnect() }
}
