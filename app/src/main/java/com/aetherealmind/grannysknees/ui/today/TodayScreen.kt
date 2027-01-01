package com.aetherealmind.grannysknees.ui.today

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.aetherealmind.grannysknees.ui.tabDestinationWindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aetherealmind.grannysknees.R
import com.aetherealmind.grannysknees.data.ForecastRepository
import com.aetherealmind.grannysknees.data.PlaceSource
import com.aetherealmind.grannysknees.data.SelectedCity
import com.aetherealmind.grannysknees.data.SelectedCityStore
import com.aetherealmind.grannysknees.location.OptionalGpsPlaceSource
import com.aetherealmind.grannysknees.sayings.GrannySaysCatalog
import com.aetherealmind.grannysknees.sayings.GrannySaysPicker
import com.aetherealmind.grannysknees.sayings.GrannySeason
import com.aetherealmind.grannysknees.sayings.SayingPlaceholders
import com.aetherealmind.grannysknees.ui.place.CitySearchScreen
import com.aetherealmind.grannysknees.weather.OpenMeteoGeocodingClient
import com.aetherealmind.grannysknees.ui.outlook.OutlookSection
import com.aetherealmind.grannysknees.ui.outlook.OutlookUiState
import com.aetherealmind.grannysknees.ui.outlook.SampleOutlookStates
import com.aetherealmind.grannysknees.ui.theme.BrandHeading
import com.aetherealmind.grannysknees.ui.theme.GrannysKneesTheme
import com.aetherealmind.grannysknees.ui.theme.indexColours
import com.aetherealmind.grannysknees.ui.theme.indexScoreColour
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Today destination entry point.
 *
 * Fetches weather at most once per local day on open; tab changes and resume
 * re-present the disk cache. Pull-to-refresh forces a network pull (and GPS
 * re-resolve when the saved place came from the phone).
 */
@Composable
internal fun TodayRoute(
    modifier: Modifier = Modifier,
    repository: ForecastRepository? = null,
    cityStore: SelectedCityStore? = null,
    sensitivityEpoch: Int = 0,
    grannySpeaksFreely: Boolean = false,
    geocoder: OpenMeteoGeocodingClient = OpenMeteoGeocodingClient(),
    provider: TodayStateProvider = FakeTodayStateProvider(),
) {
    if (repository == null) {
        TodayScreen(
            state = provider.current(),
            modifier = modifier,
            grannySpeaksFreely = grannySpeaksFreely,
        )
        return
    }

    var chosen by remember { mutableStateOf(cityStore?.read()) }
    var forceNetworkOnNextLoad by remember { mutableStateOf(false) }
    var sessionLoadKey by remember { mutableStateOf(0) }
    if (cityStore != null && chosen == null) {
        CitySearchScreen(
            geocoder = geocoder,
            onCityChosen = { city: SelectedCity ->
                cityStore.write(city)
                forceNetworkOnNextLoad = true
                chosen = city
                sessionLoadKey += 1
            },
            modifier = modifier,
        )
        return
    }

    var state by remember {
        mutableStateOf<TodayUiState>(
            TodayUiState.Loading(location = chosen?.label.orEmpty()),
        )
    }
    var outlook by remember { mutableStateOf<OutlookUiState>(OutlookUiState.Hidden) }
    var isRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val gps = remember { OptionalGpsPlaceSource(context) }
    var initialLoadDone by remember { mutableStateOf(false) }

    suspend fun presentFromDisk() {
        state = withContext(Dispatchers.IO) { repository.presentFromCache() }
        outlook = withContext(Dispatchers.IO) { repository.presentOutlookFromCache() }
    }

    suspend fun loadForecast(forceNetwork: Boolean) {
        if (forceNetwork &&
            chosen?.placeSource == PlaceSource.Gps &&
            cityStore != null &&
            gps.hasPermission()
        ) {
            val updated = withContext(Dispatchers.IO) { gps.currentCity() }
            if (updated != null) {
                withContext(Dispatchers.IO) { cityStore.write(updated) }
                chosen = updated
            }
        }
        state = withContext(Dispatchers.IO) {
            repository.loadToday(forceNetwork = forceNetwork)
        }
        outlook = withContext(Dispatchers.IO) { repository.presentOutlookFromCache() }
    }

    LaunchedEffect(repository, sessionLoadKey) {
        state = TodayUiState.Loading(location = chosen?.label.orEmpty())
        outlook = OutlookUiState.Hidden
        val forceNetwork = forceNetworkOnNextLoad
        forceNetworkOnNextLoad = false
        loadForecast(forceNetwork = forceNetwork)
        initialLoadDone = true
        while (true) {
            val wait = withContext(Dispatchers.IO) {
                repository.delayUntilNextPresentationChange()
            }
            delay(wait.toMillis().coerceAtLeast(1L))
            presentFromDisk()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!initialLoadDone) return@LifecycleEventEffect
        scope.launch { presentFromDisk() }
    }

    LaunchedEffect(sensitivityEpoch) {
        if (!initialLoadDone || sensitivityEpoch == 0) return@LaunchedEffect
        presentFromDisk()
    }

    TodayScreen(
        state = state,
        outlook = outlook,
        modifier = modifier,
        isRefreshing = isRefreshing,
        onRefresh = {
            scope.launch {
                isRefreshing = true
                try {
                    loadForecast(forceNetwork = true)
                } finally {
                    isRefreshing = false
                }
            }
        },
        onChangeCity = if (cityStore == null) {
            null
        } else {
            {
                cityStore.clear()
                chosen = null
            }
        },
        grannySpeaksFreely = grannySpeaksFreely,
    )
}

/** Stateless Today screen: shows the index, freshness, outlook and the disclaimer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodayScreen(
    state: TodayUiState,
    modifier: Modifier = Modifier,
    outlook: OutlookUiState = OutlookUiState.Hidden,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    onChangeCity: (() -> Unit)? = null,
    grannySpeaksFreely: Boolean = false,
) {
    // Hoist Granny Says above portrait/landscape so rotation only relayouts.
    val context = LocalContext.current
    val picker = remember { loadGrannySaysPicker(context.assets) }
    var sayingText by remember { mutableStateOf<String?>(null) }
    val available = state as? TodayUiState.Available
    val today = LocalDate.now()
    val season = GrannySeason.current(today.monthValue)
    LaunchedEffect(
        available?.score,
        available?.personalScore,
        grannySpeaksFreely,
        available?.forecastHasSnow,
        available?.activeWeatherTypes,
        picker,
        season,
        today,
    ) {
        if (available == null || picker == null) {
            sayingText = null
            return@LaunchedEffect
        }
        sayingText = picker.showForScore(
            score = available.score.setScale(0, RoundingMode.HALF_UP).intValueExact(),
            personalScore = available.personalScore
                ?.setScale(0, RoundingMode.HALF_UP)
                ?.intValueExact(),
            allowFreeSpeech = grannySpeaksFreely,
            season = season,
            snowInForecast = available.forecastHasSnow,
            activeWeatherTypes = available.activeWeatherTypes,
        )?.text?.let(SayingPlaceholders::render)
    }
    val onAnotherSaying: () -> Unit = {
        val next = picker?.refresh()?.text?.let(SayingPlaceholders::render)
        if (next != null) {
            sayingText = next
        }
    }
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (isLandscape) {
        LandscapeTodayScreen(
            state = state,
            modifier = modifier,
            outlook = outlook,
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            onChangeCity = onChangeCity,
            sayingText = sayingText,
            onAnotherSaying = onAnotherSaying,
            sayingAvailable = picker != null,
        )
    } else {
        PortraitTodayScreen(
            state = state,
            modifier = modifier,
            outlook = outlook,
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            onChangeCity = onChangeCity,
            sayingText = sayingText,
            onAnotherSaying = onAnotherSaying,
            sayingAvailable = picker != null,
        )
    }
}

/**
 * Landscape Today: one-line title · location · index; saying and graphs scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LandscapeTodayScreen(
    state: TodayUiState,
    modifier: Modifier = Modifier,
    outlook: OutlookUiState = OutlookUiState.Hidden,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    onChangeCity: (() -> Unit)? = null,
    sayingText: String? = null,
    onAnotherSaying: () -> Unit = {},
    sayingAvailable: Boolean = false,
) {
    Scaffold(
        modifier = modifier,
        contentWindowInsets = tabDestinationWindowInsets(),
    ) { innerPadding ->
        val body: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LandscapeChrome(
                    state = state,
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    onChangeCity = onChangeCity,
                )
                Column(
                    modifier = Modifier
                        .weight(1f, fill = true)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (state) {
                        is TodayUiState.Loading -> LoadingNotice()
                        is TodayUiState.Available -> {
                            GrannySayingBlock(
                                sayingText = sayingText,
                                onAnotherSaying = onAnotherSaying,
                                sayingAvailable = sayingAvailable,
                            )
                            LastUpdated(
                                label = state.lastUpdatedLabel,
                                isStale = state.isStale,
                            )
                        }
                        is TodayUiState.Unavailable -> {
                            OfflineNotice(
                                state = state,
                                onRefresh = onRefresh,
                                isRefreshing = isRefreshing,
                            )
                        }
                    }
                    if (outlook is OutlookUiState.Available) {
                        OutlookSection(
                            state = outlook,
                            fillAvailableHeight = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        if (onRefresh == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                body()
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                body()
            }
        }
    }
}

/**
 * Fixed landscape chrome: Today title, location, and index on one line.
 */
@Composable
private fun LandscapeChrome(
    state: TodayUiState,
    isRefreshing: Boolean,
    onRefresh: (() -> Unit)?,
    onChangeCity: (() -> Unit)?,
) {
    val location = state.location
    val locationDescription =
        stringResource(R.string.today_location_content_description, location)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.today_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = location,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = true)
                .semantics {
                    contentDescription = locationDescription
                },
        )
        if (onChangeCity != null) {
            val changeDescription = stringResource(R.string.place_change_content_description)
            TextButton(
                onClick = onChangeCity,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 1.dp)
                    .heightIn(max = 28.dp)
                    .semantics { contentDescription = changeDescription },
            ) {
                Text(
                    text = stringResource(R.string.place_change),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        if (state is TodayUiState.Available) {
            LandscapeIndexInline(state = state)
        }
        if (onRefresh != null) {
            CircularRefreshButton(
                onClick = onRefresh,
                contentDescription = stringResource(R.string.today_refresh_content_description),
                busy = isRefreshing,
                buttonSize = 28.dp,
                iconSize = 16.dp,
            )
        }
    }
}

/** Compact score + band for the landscape chrome row. */
@Composable
private fun LandscapeIndexInline(state: TodayUiState.Available) {
    val bandLabel = bandLabel(state.band)
    val scoreLabel = state.scoreLabel
    val personalLabel = state.personalScoreLabel
    val scoreDescription = if (personalLabel == null) {
        stringResource(
            R.string.today_index_content_description,
            scoreLabel,
            bandLabel,
        )
    } else {
        stringResource(
            R.string.today_index_personal_content_description,
            scoreLabel,
            personalLabel,
            bandLabel,
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = scoreDescription
        },
    ) {
        Text(
            text = scoreLabel,
            style = MaterialTheme.typography.titleLarge,
            color = indexScoreColour(state.score),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
        if (personalLabel != null) {
            Text(
                text = "($personalLabel)",
                style = MaterialTheme.typography.titleMedium,
                color = indexScoreColour(state.personalScore ?: state.score, personal = true),
                maxLines = 1,
                softWrap = false,
            )
        }
        BandPill(band = state.band, label = bandLabel)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PortraitTodayScreen(
    state: TodayUiState,
    modifier: Modifier = Modifier,
    outlook: OutlookUiState = OutlookUiState.Hidden,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    onChangeCity: (() -> Unit)? = null,
    sayingText: String? = null,
    onAnotherSaying: () -> Unit = {},
    sayingAvailable: Boolean = false,
) {
    Scaffold(
        modifier = modifier,
        contentWindowInsets = tabDestinationWindowInsets(),
        topBar = {
            TopAppBar(
                title = {
                    BrandHeading(title = stringResource(R.string.today_title))
                },
                actions = {
                    if (onRefresh != null) {
                        val refreshDescription =
                            stringResource(R.string.today_refresh_content_description)
                        TextButton(
                            onClick = onRefresh,
                            enabled = !isRefreshing,
                            modifier = Modifier.semantics {
                                contentDescription = refreshDescription
                            },
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(stringResource(R.string.today_refresh))
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val body: @Composable () -> Unit = {
            // No vertical scroll: header stays compact and outlook fills leftover height
            // so Today fits phones of different sizes without scrolling.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when (state) {
                    is TodayUiState.Loading -> {
                        LocationHeader(
                            location = state.location,
                            onChangeCity = onChangeCity,
                        )
                        LoadingNotice(
                            modifier = Modifier.weight(1f, fill = true),
                        )
                    }

                    is TodayUiState.Available -> {
                        // Tight location → score; saying keeps its own breathing room.
                        Column(
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            LocationHeader(
                                location = state.location,
                                onChangeCity = onChangeCity,
                            )
                            IndexCard(
                                state = state,
                                sayingText = sayingText,
                                onAnotherSaying = onAnotherSaying,
                                sayingAvailable = sayingAvailable,
                            )
                        }
                        LastUpdated(
                            label = state.lastUpdatedLabel,
                            isStale = state.isStale,
                        )
                    }

                    is TodayUiState.Unavailable -> {
                        LocationHeader(
                            location = state.location,
                            onChangeCity = onChangeCity,
                        )
                        OfflineNotice(
                            state = state,
                            onRefresh = onRefresh,
                            isRefreshing = isRefreshing,
                            modifier = Modifier.weight(1f, fill = true),
                        )
                    }
                }
                if (outlook is OutlookUiState.Available) {
                    OutlookSection(
                        state = outlook,
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .fillMaxWidth(),
                    )
                }
            }
        }
        if (onRefresh == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                body()
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                body()
            }
        }
    }
}

@Composable
private fun LocationHeader(location: String, onChangeCity: (() -> Unit)?) {
    val locationDescription =
        stringResource(R.string.today_location_content_description, location)
    val changeDescription = stringResource(R.string.place_change_content_description)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = location,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics {
                    contentDescription = locationDescription
                },
        )
        if (onChangeCity != null) {
            TextButton(
                onClick = onChangeCity,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 1.dp)
                    .heightIn(max = 28.dp)
                    .semantics { contentDescription = changeDescription },
            ) {
                Text(
                    text = stringResource(R.string.place_change),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun IndexCard(
    state: TodayUiState.Available,
    sayingText: String? = null,
    onAnotherSaying: () -> Unit = {},
    sayingAvailable: Boolean = false,
) {
    val bandLabel = bandLabel(state.band)
    val scoreLabel = state.scoreLabel
    val personalLabel = state.personalScoreLabel
    val scoreDescription = if (personalLabel == null) {
        stringResource(
            R.string.today_index_content_description,
            scoreLabel,
            bandLabel,
        )
    } else {
        stringResource(
            R.string.today_index_personal_content_description,
            scoreLabel,
            personalLabel,
            bandLabel,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = scoreDescription
            },
        ) {
            Text(
                text = scoreLabel,
                style = MaterialTheme.typography.headlineMedium,
                color = indexScoreColour(state.score),
                maxLines = 1,
                softWrap = false,
            )
            if (personalLabel != null) {
                Text(
                    text = "($personalLabel)",
                    style = MaterialTheme.typography.titleLarge,
                    color = indexScoreColour(state.personalScore ?: state.score, personal = true),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(modifier = Modifier.weight(1f, fill = true))
            BandPill(band = state.band, label = bandLabel)
        }
        Text(
            text = bandCaption(state.band),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GrannySayingBlock(
            sayingText = sayingText,
            onAnotherSaying = onAnotherSaying,
            sayingAvailable = sayingAvailable,
        )
    }
}

/**
 * Granny Says line with refresh. Lives under the index in portrait, and inside
 * the scroll stack in landscape so graphs keep the leftover height.
 *
 * Saying text is owned by [TodayScreen] so orientation changes do not re-pick.
 */
@Composable
private fun GrannySayingBlock(
    sayingText: String?,
    onAnotherSaying: () -> Unit,
    sayingAvailable: Boolean,
) {
    // Reserve two saying lines so short quotes do not jump the layout; grow when
    // a longer saying needs more than two lines.
    if (sayingAvailable) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 6.dp),
        ) {
            CircularRefreshButton(
                onClick = onAnotherSaying,
                contentDescription = stringResource(R.string.today_another_saying),
                buttonSize = 28.dp,
                iconSize = 16.dp,
                enabled = sayingText != null,
            )
            Text(
                text = sayingText.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = true,
                minLines = 2,
                modifier = Modifier.weight(1f, fill = true),
            )
        }
    }
}
/** Round refresh control shared by the top bar and Another saying. */
@Composable
private fun CircularRefreshButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.size(buttonSize),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(iconSize),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Loads the packaged Granny Says list, or null when the asset is missing or
 * unreadable so Today still paints without a saying.
 */
private fun loadGrannySaysPicker(assets: android.content.res.AssetManager): GrannySaysPicker? {
    return try {
        assets.open("granny-says.json").use { stream ->
            GrannySaysPicker(GrannySaysCatalog.fromStream(stream))
        }
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        // Malformed JSON / parse errors must not crash Today.
        null
    }
}

@Composable
private fun BandPill(band: TodayScoreBand, label: String) {
    val colours = indexColours()
    val (container, onContainer) = when (band) {
        TodayScoreBand.Easing -> colours.relief to colours.onRelief
        TodayScoreBand.Steady -> colours.steady to MaterialTheme.colorScheme.onSurface
        TodayScoreBand.Noticeable -> colours.provocationWell to colours.provocation
        TodayScoreBand.Rough, TodayScoreBand.Stormy ->
            colours.provocation to colours.onProvocation
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = onContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun LastUpdated(label: String, isStale: Boolean) {
    val text = if (isStale) {
        stringResource(R.string.today_stale_line, label)
    } else {
        stringResource(R.string.today_updated, label)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LoadingNotice(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.today_loading_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.today_loading_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun OfflineNotice(
    state: TodayUiState.Unavailable,
    modifier: Modifier = Modifier,
    onRefresh: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
) {
    val titleRes = when (state.reason) {
        UnavailableReason.EMPTY -> R.string.today_offline_title
        UnavailableReason.EXPIRED -> R.string.today_expired_title
        UnavailableReason.INVALID_HOUR -> R.string.today_invalid_hour_title
    }
    val bodyRes = when (state.reason) {
        UnavailableReason.EMPTY -> R.string.today_offline_body
        UnavailableReason.EXPIRED -> R.string.today_expired_body
        UnavailableReason.INVALID_HOUR -> R.string.today_invalid_hour_body
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.today_last_updated, state.lastUpdatedLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onRefresh != null &&
                (state.reason == UnavailableReason.EXPIRED ||
                    state.reason == UnavailableReason.EMPTY)
            ) {
                Button(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.today_refresh))
                }
            }
        }
    }
}

@Composable
private fun bandLabel(band: TodayScoreBand): String = stringResource(
    when (band) {
        TodayScoreBand.Easing -> R.string.today_band_easing
        TodayScoreBand.Steady -> R.string.today_band_steady
        TodayScoreBand.Noticeable -> R.string.today_band_noticeable
        TodayScoreBand.Rough -> R.string.today_band_rough
        TodayScoreBand.Stormy -> R.string.today_band_stormy
    },
)

@Composable
private fun bandCaption(band: TodayScoreBand): String = stringResource(
    when (band) {
        TodayScoreBand.Easing -> R.string.today_caption_easing
        TodayScoreBand.Steady -> R.string.today_caption_steady
        TodayScoreBand.Noticeable -> R.string.today_caption_noticeable
        TodayScoreBand.Rough -> R.string.today_caption_rough
        TodayScoreBand.Stormy -> R.string.today_caption_stormy
    },
)

@Preview(name = "Fresh", showBackground = true)
@Composable
private fun TodayScreenFreshPreview() {
    GrannysKneesTheme {
        TodayScreen(state = SampleTodayStates.fresh, outlook = SampleOutlookStates.withGap)
    }
}

@Preview(name = "Stale", showBackground = true)
@Composable
private fun TodayScreenStalePreview() {
    GrannysKneesTheme {
        TodayScreen(state = SampleTodayStates.stale)
    }
}

@Preview(name = "Offline", showBackground = true)
@Composable
private fun TodayScreenOfflinePreview() {
    GrannysKneesTheme {
        TodayScreen(state = SampleTodayStates.offline)
    }
}
