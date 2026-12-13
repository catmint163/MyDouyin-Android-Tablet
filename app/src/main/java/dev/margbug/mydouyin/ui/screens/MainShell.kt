package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.content.res.Configuration
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.GitHubUpdates
import dev.margbug.mydouyin.data.PlatformCard
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.UpdateStatus
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.LocalAutoHidePlaybackControls
import dev.margbug.mydouyin.ui.components.LocalStretchVideoToFill
import dev.margbug.mydouyin.ui.components.LocalFeedPlaybackControls
import dev.margbug.mydouyin.ui.components.PlaybackControlsVisibility
import dev.margbug.mydouyin.ui.components.observePlaybackControls
import dev.margbug.mydouyin.ui.cupertino.CupertinoTabItem
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalLiquidGlassEnabled
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.state.AppSessionState
import dev.margbug.mydouyin.ui.state.BiliSubTab
import dev.margbug.mydouyin.ui.state.DouyinSubTab
import dev.margbug.mydouyin.ui.state.HgTab
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import dev.margbug.mydouyin.ui.theme.MyDouyinTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class RootTab { HOME, SEARCH, HISTORY, MINE }

private sealed interface OverlayRoute {
    data object None : OverlayRoute
    data object DouyinLogin : OverlayRoute
    data class Account(val mode: AppMode, val account: SourceAccount) : OverlayRoute
    data class DouyinAuthor(val video: DyVideo, val followRequested: Boolean, val own: Boolean = false) : OverlayRoute
    data class DouyinAuthorVideo(val video: DyVideo, val author: DouyinAuthor) : OverlayRoute
    data class DouyinSearchPlayer(val video: DyVideo) : OverlayRoute
    data class HongguoPlayer(val seriesId: String, val episodeIndex: Int) : OverlayRoute
    data class BiliPlayer(val bvid: String, val cid: Long) : OverlayRoute
    data class PlatformPlayer(
        val card: PlatformCard,
        val returnTo: OverlayRoute = None,
        val offlineUrl: String? = null,
        val offlineMime: String? = null
    ) : OverlayRoute
}

@Composable
fun MainShell(
    repo: CoreRepository,
    settingsStore: SettingsStore,
    showFirstLaunchNotice: Boolean,
    onFirstLaunchNoticeDismissed: () -> Unit,
    pictureInPicture: Boolean
) {
    val coreState by CoreManager.state.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    val sessionState = remember { AppSessionState() }
    val profileState = rememberSaveableStateHolder()

    val enabledSources = remember(settings.hiddenSourceIds) { settings.enabledSources }
    var activeMode by remember { mutableStateOf(enabledSources.first()) }
    var rootTab by remember { mutableStateOf(RootTab.HOME) }
    var youtubeSection by remember { mutableStateOf(PlatformSection.HOME) }
    var tiktokSection by remember { mutableStateOf(PlatformSection.FOR_YOU) }
    var overlay by remember { mutableStateOf<OverlayRoute>(OverlayRoute.None) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var firstLaunchNotice by remember { mutableStateOf(showFirstLaunchNotice) }
    var account by remember(activeMode) { mutableStateOf<SourceAccount?>(null) }
    var accountRevision by remember { mutableIntStateOf(0) }
    var douyinInbox by remember(activeMode) { mutableStateOf<DouyinInbox?>(null) }
    var unreadNotices by remember(activeMode) { mutableIntStateOf(0) }
    var loginMode by remember { mutableStateOf<AppMode?>(null) }
    var managingSubscriptions by remember { mutableStateOf(false) }
    var subscriptionsRevision by remember { mutableIntStateOf(0) }

    LaunchedEffect(enabledSources) {
        if (activeMode !in enabledSources) {
            activeMode = enabledSources.first()
            sessionState.search.query = ""
        }
    }

    LaunchedEffect(activeMode, accountRevision, coreState) {
        if (coreState !is CoreState.Ready) return@LaunchedEffect
        account = try {
            loadSourceAccount(activeMode, context, repo)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    val douyinSignedIn = activeMode == AppMode.DOUYIN && account != null
    LaunchedEffect(douyinSignedIn, coreState, douyinInbox) {
        if (!douyinSignedIn) unreadNotices = 0
        if (!douyinSignedIn || coreState !is CoreState.Ready) return@LaunchedEffect
        while (true) {
            try {
                unreadNotices = repo.dyUnreadNotices()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the last known count while the service is unavailable.
            }
            delay(60_000)
        }
    }
    var feedControls by remember { mutableStateOf<PlaybackControlsVisibility?>(null) }
    val registerFeedControls: (PlaybackControlsVisibility, Boolean) -> Unit = remember {
        { controls, active ->
            if (active) feedControls = controls
            else if (feedControls === controls) feedControls = null
        }
    }

    var hasInnerFullScreenOverlay by remember { mutableStateOf(false) }
    var searchFocusRequest by remember { mutableIntStateOf(0) }
    var searchSubmitRequest by remember { mutableIntStateOf(0) }

    var dyRefreshSignal by remember { mutableIntStateOf(0) }
    var hgRefreshSignal by remember { mutableIntStateOf(0) }
    var biliRefreshSignal by remember { mutableIntStateOf(0) }

    val hazeState = remember { HazeState() }
    val scope = rememberCoroutineScope()
    var updateStatus by remember { mutableStateOf<UpdateStatus?>(null) }
    var updateNotice by remember { mutableStateOf<UpdateStatus.Available?>(null) }
    var lastUpdateCheck by remember { mutableLongStateOf(-1L) }

    fun checkForUpdates() {
        if (updateStatus == UpdateStatus.Checking) return
        lastUpdateCheck = SystemClock.elapsedRealtime()
        updateStatus = UpdateStatus.Checking
        scope.launch {
            val result = GitHubUpdates.check()
            updateStatus = result
            updateNotice = result as? UpdateStatus.Available
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (lastUpdateCheck < 0 || SystemClock.elapsedRealtime() - lastUpdateCheck >= 60 * 60 * 1000L) {
            checkForUpdates()
        }
    }

    val focus = LocalFocusManager.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val interfaceDensity = remember(density, settings.interfaceScale) {
        Density(density.density * settings.interfaceScale / 100f, density.fontScale)
    }
    val tabletLayout = configuration.screenWidthDp >= 800 &&
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    fun openDouyinVideoInFeed(v: DyVideo) {
        if (v.isLive) {
            activeMode = AppMode.DOUYIN
            rootTab = RootTab.HOME
            sessionState.douyin.activeLiveRoom = v
            return
        }
        val feed = sessionState.douyin.feed
        feed.videos = listOf(v) + feed.videos.filterNot { it.id == v.id }
        feed.pageIndex = 0
        sessionState.douyin.activeTab = DouyinSubTab.RECOMMEND
        sessionState.douyin.selectedGridVideo = null
        sessionState.douyin.activeLiveRoom = null
        activeMode = AppMode.DOUYIN
        rootTab = RootTab.HOME
    }

    val platformSections = when (activeMode) {
        AppMode.YOUTUBE -> PlatformSection.youtube
        AppMode.TIKTOK -> PlatformSection.tiktok
        else -> emptyList()
    }
    val platformSection = if (activeMode == AppMode.TIKTOK) tiktokSection else youtubeSection
    val tiktokFeed = activeMode == AppMode.TIKTOK &&
        platformSection in setOf(PlatformSection.FOR_YOU, PlatformSection.FOLLOWING)
    fun openPlatformSection(section: PlatformSection) {
        if (activeMode == AppMode.TIKTOK) tiktokSection = section else youtubeSection = section
        rootTab = RootTab.HOME
        overlay = OverlayRoute.None
    }

    val desktopTabs = buildList {
        if (platformSections.isNotEmpty()) {
            platformSections.forEach { section ->
                add(Triple(section.tab, rootTab == RootTab.HOME && platformSection == section, { openPlatformSection(section) }))
            }
            add(Triple(CupertinoTabItem("引力场", Icons.Default.TrackChanges), rootTab == RootTab.SEARCH, { rootTab = RootTab.SEARCH }))
            add(Triple(CupertinoTabItem("设置", Icons.Default.Settings), rootTab == RootTab.MINE, { rootTab = RootTab.MINE }))
            return@buildList
        }
        if (activeMode == AppMode.DOUYIN) {
            add(Triple(CupertinoTabItem("历史", Icons.Default.History), rootTab == RootTab.HISTORY, { rootTab = RootTab.HISTORY }))
        }
        add(Triple(CupertinoTabItem("引力场", Icons.Default.TrackChanges), rootTab == RootTab.SEARCH, { rootTab = RootTab.SEARCH }))
        if (activeMode != AppMode.DOUYIN) {
            add(Triple(CupertinoTabItem("历史", Icons.Default.History), rootTab == RootTab.HISTORY, { rootTab = RootTab.HISTORY }))
        }
        when (activeMode) {
            AppMode.DOUYIN -> {
                val entries = listOf(
                    DouyinSubTab.PICKS to Icons.Default.Explore,
                    DouyinSubTab.RECOMMEND to Icons.Default.AutoAwesome,
                    DouyinSubTab.FOLLOWING to Icons.Default.PersonAdd,
                    DouyinSubTab.FRIENDS to Icons.Default.Group,
                    DouyinSubTab.LIVE to Icons.Default.LiveTv,
                    DouyinSubTab.DRAMA to Icons.Default.SmartDisplay
                )
                entries.forEach { (tab, icon) ->
                    add(Triple(CupertinoTabItem(tab.label, icon), rootTab == RootTab.HOME && sessionState.douyin.activeTab == tab, {
                        if (rootTab == RootTab.HOME && sessionState.douyin.activeTab == tab) dyRefreshSignal++
                        sessionState.douyin.activeTab = tab
                        rootTab = RootTab.HOME
                    }))
                }
            }
            AppMode.HONGGUO -> HgTab.entries.forEach { tab ->
                add(Triple(CupertinoTabItem(tab.label, Icons.Default.PlayCircle), rootTab == RootTab.HOME && sessionState.hongguo.activeTab == tab, {
                    if (rootTab == RootTab.HOME && sessionState.hongguo.activeTab == tab) hgRefreshSignal++
                    sessionState.hongguo.activeTab = tab
                    rootTab = RootTab.HOME
                }))
            }
            AppMode.BILI -> BiliSubTab.entries.forEach { tab ->
                val icon = when (tab) {
                    BiliSubTab.RECOMMEND -> Icons.Default.Explore
                    BiliSubTab.REGION -> Icons.Default.GridView
                    BiliSubTab.POPULAR -> Icons.Default.LocalFireDepartment
                    BiliSubTab.RANK -> Icons.AutoMirrored.Filled.TrendingUp
                    BiliSubTab.LIVE -> Icons.Default.LiveTv
                }
                add(Triple(CupertinoTabItem(tab.label, icon), rootTab == RootTab.HOME && sessionState.bili.activeTab == tab, {
                    if (rootTab == RootTab.HOME && sessionState.bili.activeTab == tab) biliRefreshSignal++
                    sessionState.bili.activeTab = tab
                    rootTab = RootTab.HOME
                }))
            }
            else -> add(Triple(CupertinoTabItem("首页", Icons.Default.Home), rootTab == RootTab.HOME, { rootTab = RootTab.HOME }))
        }
        add(Triple(CupertinoTabItem("设置", Icons.Default.Settings), rootTab == RootTab.MINE, { rootTab = RootTab.MINE }))
    }

    val douyinRecommendation = activeMode == AppMode.DOUYIN && rootTab == RootTab.HOME &&
        sessionState.douyin.activeTab == DouyinSubTab.RECOMMEND
    BackHandler(enabled = overlay != OverlayRoute.None || rootTab != RootTab.HOME) {
        if (overlay != OverlayRoute.None) {
            overlay = when (val current = overlay) {
                is OverlayRoute.PlatformPlayer -> current.returnTo
                is OverlayRoute.DouyinAuthorVideo -> current.author
                else -> OverlayRoute.None
            }
        } else {
            rootTab = RootTab.HOME
        }
    }

    LaunchedEffect(activeMode, rootTab) {
        if (rootTab != RootTab.HOME || (activeMode != AppMode.DOUYIN && activeMode != AppMode.HONGGUO && activeMode != AppMode.BILI)) {
            hasInnerFullScreenOverlay = false
        }
    }

    MyDouyinTheme(themeMode = settings.themeMode, appMode = activeMode) {
        val c = LocalCupertinoColors.current
        val fullBleedDarkFeed = tiktokFeed || (activeMode == AppMode.DOUYIN && sessionState.douyin.activeTab == DouyinSubTab.RECOMMEND) ||
            (activeMode == AppMode.HONGGUO && sessionState.hongguo.activeTab == HgTab.DISCOVER)
        val isDarkMediaBackdrop = (rootTab == RootTab.HOME && fullBleedDarkFeed) ||
            overlay != OverlayRoute.None ||
            hasInnerFullScreenOverlay

        val view = LocalView.current
        val ownsStatusBar = overlay == OverlayRoute.None && !hasInnerFullScreenOverlay && !pictureInPicture
        val douyinControlsHidden = ownsStatusBar && douyinRecommendation &&
            settings.autoHidePlaybackControls && feedControls?.visible == false
        val hideStatusBar = douyinControlsHidden && settings.autoHideStatusBar
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                val lightBars = !c.isDark && !isDarkMediaBackdrop
                controller.isAppearanceLightStatusBars = lightBars
                controller.isAppearanceLightNavigationBars = lightBars
            }
            LaunchedEffect(view, ownsStatusBar, hideStatusBar) {
                if (!ownsStatusBar) return@LaunchedEffect
                val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
                val controller = WindowCompat.getInsetsController(window, view)
                if (hideStatusBar) {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
            }
        }

        CompositionLocalProvider(
            LocalDouyinSignedIn provides douyinSignedIn,
            LocalOpenDouyinLogin provides {
                douyinInbox = null
                overlay = OverlayRoute.DouyinLogin
            },
            LocalHazeState provides hazeState,
            LocalLiquidGlassEnabled provides settings.liquidGlassEnabled,
            LocalOnDarkMedia provides isDarkMediaBackdrop,
            LocalAutoHidePlaybackControls provides settings.autoHidePlaybackControls,
            LocalStretchVideoToFill provides settings.stretchVideoToFill,
            LocalDouyinSpeedChange provides { speed ->
                settingsStore.update { it.copy(douyinPlaybackSpeed = speed) }
            },
            LocalDouyinQualityChange provides { resolution ->
                settingsStore.update {
                    it.copy(douyinHighestQuality = false, douyinPreferredResolution = resolution)
                }
            },
            LocalFeedPlaybackControls provides registerFeedControls,
            LocalOpenDouyinAuthor provides { video, followRequested ->
                overlay = OverlayRoute.DouyinAuthor(video, followRequested)
            },
            LocalOpenDouyinPanelVideo provides { video ->
                overlay = OverlayRoute.None
                sessionState.douyin.selectedGridVideo = null
                openDouyinVideoInFeed(video)
            },
            LocalOpenDouyinPanelSearch provides { keyword ->
                overlay = OverlayRoute.None
                activeMode = AppMode.DOUYIN
                sessionState.search.query = keyword
                rootTab = RootTab.SEARCH
                searchSubmitRequest++
            },
            LocalDouyinCommentAccountSynced provides { accountRevision++ },
            LocalTabletLayout provides tabletLayout,
            LocalPlatformPictureInPicture provides pictureInPicture,
            LocalDensity provides interfaceDensity
        ) {
            Surface(
                color = c.background,
                modifier = Modifier.fillMaxSize()
            ) {
                when (val cs = coreState) {
                    is CoreState.Initializing -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = c.accent)
                                Text("正在启动 Rust 核心引擎...", color = c.secondaryLabel)
                            }
                        }
                    }
                    is CoreState.Error -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("核心启动失败：${cs.message}", color = c.systemRed)
                        }
                    }
                    is CoreState.Ready -> {
                        val searchResults = key(rootTab) { rememberSourceSearchResults(activeMode, repo) }
                        when (val ov = overlay) {
                            OverlayRoute.DouyinLogin -> DouyinLoginScreen(
                                repo = repo,
                                onLoginSuccess = {
                                    overlay = OverlayRoute.None
                                    accountRevision++
                                    if (rootTab == RootTab.SEARCH && activeMode == AppMode.DOUYIN &&
                                        sessionState.search.query.isNotBlank()
                                    ) {
                                        searchSubmitRequest++
                                    }
                                },
                                onBack = { overlay = OverlayRoute.None }
                            )
                            is OverlayRoute.Account -> SourceAccountHome(
                                mode = ov.mode,
                                account = ov.account,
                                onOpen = { overlay = OverlayRoute.PlatformPlayer(it, ov) },
                                onBack = { overlay = OverlayRoute.None },
                                onSwitchAccount = if (ov.mode == AppMode.DOUYIN) {
                                    { overlay = OverlayRoute.DouyinLogin }
                                } else null,
                                onLogout = when (ov.mode) {
                                    AppMode.DOUYIN, AppMode.TVBOX -> null
                                    else -> ({
                                        if (ov.mode == AppMode.BILI) repo.biliLogout()
                                        else PlatformCore.get(context).logout(ov.mode.sourceId)
                                        account = null
                                        accountRevision++
                                    })
                                }
                            )
                            is OverlayRoute.DouyinAuthor -> profileState.SaveableStateProvider(
                                if (ov.own) "douyin-self:${ov.video.authorId}" else "douyin-author"
                            ) {
                                DouyinAuthorScreen(
                                    repo = repo,
                                    video = ov.video,
                                    followRequested = ov.followRequested,
                                    own = ov.own,
                                    onPlay = { overlay = OverlayRoute.DouyinAuthorVideo(it, ov) },
                                    onSwitchAccount = { overlay = OverlayRoute.DouyinLogin },
                                    onBack = { overlay = OverlayRoute.None }
                                )
                            }
                            is OverlayRoute.DouyinAuthorVideo -> DouyinFullScreenSinglePlayer(
                                repo = repo, settings = settings, video = ov.video, onClose = { overlay = ov.author }
                            )
                            is OverlayRoute.DouyinSearchPlayer -> {
                                val close = { overlay = OverlayRoute.None }
                                if (ov.video.isLive) {
                                    DouyinLivePlayerOverlay(repo = repo, room = ov.video, onClose = close)
                                } else {
                                    DouyinFullScreenSinglePlayer(
                                        repo = repo, settings = settings, video = ov.video, onClose = close
                                    )
                                }
                            }
                            is OverlayRoute.HongguoPlayer -> HongguoPlayerScreen(
                                repo = repo,
                                settings = settings,
                                seriesId = ov.seriesId,
                                initialEpisodeIndex = ov.episodeIndex,
                                onBack = { overlay = OverlayRoute.None }
                            )
                            is OverlayRoute.BiliPlayer -> key(ov.bvid, ov.cid) {
                                BiliPlayerScreen(
                                    repo = repo,
                                    settings = settings,
                                    initialBvid = ov.bvid,
                                    initialCid = ov.cid,
                                    onOpenVideo = { bvid, cid -> overlay = OverlayRoute.BiliPlayer(bvid, cid) },
                                    onPreferredQnChanged = { qn ->
                                        settingsStore.update { it.copy(biliPreferredQn = qn) }
                                    },
                                    onBack = { overlay = OverlayRoute.None }
                                )
                            }
                            is OverlayRoute.PlatformPlayer -> {
                                val videoMode = enabledSources.firstOrNull { it.sourceId == ov.card.source }
                                if (videoMode == AppMode.YOUTUBE || videoMode == AppMode.TIKTOK) {
                                    key(ov.card.id, ov.offlineUrl) {
                                        PlatformWatchScreen(
                                            card = ov.card, signedIn = account != null, onLogin = { loginMode = videoMode },
                                            onBack = { overlay = ov.returnTo },
                                            onOpenRelated = { overlay = OverlayRoute.PlatformPlayer(it, ov) },
                                            historyScope = scope,
                                            offlineUrl = ov.offlineUrl, offlineMime = ov.offlineMime,
                                            navigation = { modifier ->
                                                TabletNavigation(platformSections.map { it.tab },
                                                    platformSections.indexOf(platformSection),
                                                    onSelect = { openPlatformSection(platformSections[it]) },
                                                    dividerAfter = setOf(1),
                                                    modifier = modifier.statusBarsPadding().navigationBarsPadding())
                                            }
                                        )
                                    }
                                } else PlatformVideoPlayer(ov.card, historyScope = scope, onBack = { overlay = ov.returnTo })
                            }
                            OverlayRoute.None -> {
                                var switcherOpen by remember { mutableStateOf(false) }
                                val showTabletChrome = tabletLayout && !hasInnerFullScreenOverlay && !pictureInPicture
                                val playingFeed = rootTab == RootTab.HOME && fullBleedDarkFeed
                                val tabletInsets = if (showTabletChrome && !playingFeed) {
                                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                } else {
                                    Modifier
                                }
                                Box(Modifier.fillMaxSize().then(tabletInsets)) {
                                    val activeControls = feedControls.takeIf { playingFeed && !tiktokFeed }
                                    val showNavigation = !settings.autoHidePlaybackControls || activeControls?.visible != false
                                    val navigationInput = activeControls?.let { Modifier.observePlaybackControls(it) } ?: Modifier
                                    val contentInsets = when {
                                        playingFeed -> Modifier
                                        showTabletChrome -> Modifier.statusBarsPadding().navigationBarsPadding().padding(
                                            start = TabletRailGutter,
                                            top = DesktopHeaderHeight,
                                            end = 16.dp,
                                            bottom = 16.dp
                                        )
                                        !hasInnerFullScreenOverlay -> Modifier.statusBarsPadding().padding(top = DesktopHeaderHeight + 45.dp)
                                        else -> Modifier
                                    }
                                    Box(Modifier.fillMaxSize().hazeSource(state = hazeState).then(contentInsets)) {
                                        when (rootTab) {
                                            RootTab.HOME -> {
                                                when (activeMode) {
                                                    AppMode.DOUYIN -> DouyinScreen(
                                                        repo = repo,
                                                        settings = settings,
                                                        state = sessionState.douyin,
                                                        accountKey = account?.let { it.profile?.lastPathSegment ?: it.name },
                                                        onLogin = { overlay = OverlayRoute.DouyinLogin },
                                                        refreshSignal = dyRefreshSignal,
                                                        isScreenActive = (rootTab == RootTab.HOME && activeMode == AppMode.DOUYIN && overlay == OverlayRoute.None),
                                                        showSubTabs = false,
                                                        onFullScreenOverlayChange = { inner ->
                                                            hasInnerFullScreenOverlay = inner
                                                        }
                                                    )
                                                    AppMode.HONGGUO -> HongguoScreen(
                                                        repo = repo,
                                                        settings = settings,
                                                        state = sessionState.hongguo,
                                                        refreshSignal = hgRefreshSignal,
                                                        isScreenActive = (rootTab == RootTab.HOME && activeMode == AppMode.HONGGUO && overlay == OverlayRoute.None),
                                                        showSubTabs = false,
                                                        onFullScreenOverlayChange = { inner ->
                                                            hasInnerFullScreenOverlay = inner
                                                        },
                                                        onOpenSeries = { sid, ep ->
                                                            overlay = OverlayRoute.HongguoPlayer(sid, ep)
                                                        }
                                                    )
                                                    AppMode.BILI -> BiliScreen(
                                                        repo = repo,
                                                        state = sessionState.bili,
                                                        refreshSignal = biliRefreshSignal,
                                                        showSubTabs = false,
                                                        onFullScreenOverlayChange = { inner ->
                                                            hasInnerFullScreenOverlay = inner
                                                        },
                                                        onOpenVideo = { bvid, cid ->
                                                            overlay = OverlayRoute.BiliPlayer(bvid, cid)
                                                        }
                                                    )
                                                    AppMode.YOUTUBE, AppMode.TIKTOK -> when (platformSection) {
                                                        PlatformSection.HISTORY -> PlatformHistoryScreen(activeMode.sourceId) {
                                                            overlay = OverlayRoute.PlatformPlayer(it)
                                                        }
                                                        PlatformSection.DOWNLOADS -> PlatformDownloadsScreen(activeMode.sourceId) { card, uri, mime ->
                                                            overlay = OverlayRoute.PlatformPlayer(card, offlineUrl = uri, offlineMime = mime)
                                                        }
                                                        PlatformSection.FOR_YOU, PlatformSection.FOLLOWING -> key(platformSection) {
                                                            TikTokFeedWatch(platformSection, account != null, accountRevision,
                                                                onLogin = { loginMode = AppMode.TIKTOK },
                                                                onFullscreenChanged = { hasInnerFullScreenOverlay = it },
                                                                historyScope = scope)
                                                        }
                                                        else -> PlatformBrowse(
                                                            mode = activeMode,
                                                            onOpen = { overlay = OverlayRoute.PlatformPlayer(it) },
                                                            onSearch = { rootTab = RootTab.SEARCH },
                                                            section = platformSection,
                                                            accountRevision = accountRevision,
                                                            onLogin = { loginMode = activeMode }
                                                        )
                                                    }
                                                    else -> key(accountRevision, subscriptionsRevision) {
                                                        PlatformBrowse(
                                                            mode = activeMode,
                                                            onOpen = { overlay = OverlayRoute.PlatformPlayer(it) },
                                                            onSearch = { rootTab = RootTab.SEARCH }
                                                        )
                                                    }
                                                }
                                            }
                                            RootTab.SEARCH -> SearchScreen(
                                                mode = activeMode,
                                                state = sessionState.search,
                                                searchResults = searchResults,
                                                focusRequest = searchFocusRequest,
                                                onSearchFocused = { searchFocusRequest = 0 },
                                                submitRequest = searchSubmitRequest,
                                                onSearchSubmitted = { searchSubmitRequest = 0 },
                                                onOpenDouyinVideo = { overlay = OverlayRoute.DouyinSearchPlayer(it) },
                                                onOpenPlatformVideo = { overlay = OverlayRoute.PlatformPlayer(it) },
                                                onDouyinLogin = { overlay = OverlayRoute.DouyinLogin },
                                                onOpenHongguoSeries = { sid, ep ->
                                                    activeMode = AppMode.HONGGUO
                                                    overlay = OverlayRoute.HongguoPlayer(sid, ep)
                                                },
                                                onOpenBiliVideo = { bvid, cid ->
                                                    activeMode = AppMode.BILI
                                                    overlay = OverlayRoute.BiliPlayer(bvid, cid)
                                                }
                                            )
                                            RootTab.HISTORY -> if (activeMode == AppMode.DONGPIAN) {
                                                PlatformHistoryScreen(activeMode.sourceId) { overlay = OverlayRoute.PlatformPlayer(it) }
                                            } else HistoryScreen(
                                                repo = repo,
                                                state = sessionState.history,
                                                onOpenItem = { item ->
                                                    when (item.src) {
                                                        "hongguo" -> {
                                                            activeMode = AppMode.HONGGUO
                                                            overlay = OverlayRoute.HongguoPlayer(item.id, item.ep.coerceAtLeast(1))
                                                        }
                                                        "bili" -> {
                                                            activeMode = AppMode.BILI
                                                            overlay = OverlayRoute.BiliPlayer(item.id, item.cid)
                                                        }
                                                        else -> {
                                                            scope.launch {
                                                                val existing = sessionState.douyin.feed.videos.firstOrNull { it.id == item.id }
                                                                val target = existing ?: runCatching { repo.dyVideo(item.id) }.getOrNull()
                                                                if (target != null) {
                                                                    openDouyinVideoInFeed(target)
                                                                } else {
                                                                    activeMode = AppMode.DOUYIN
                                                                    rootTab = RootTab.HOME
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                            RootTab.MINE -> SettingsScreen(
                                                settingsStore = settingsStore,
                                                settings = settings,
                                                updateStatus = updateStatus,
                                                onCheckForUpdates = ::checkForUpdates
                                            )
                                        }
                                    }

                                    val showSourceSwitcher = !douyinControlsHidden || !settings.autoHideSourceSwitcher
                                    val showHeaderActions = !douyinControlsHidden || !settings.autoHideHeaderActions
                                    val showHeaderSearch = settings.showHeaderSearch && showNavigation
                                    if (!hasInnerFullScreenOverlay && !pictureInPicture &&
                                        (showSourceSwitcher || showHeaderActions || showHeaderSearch || (!tabletLayout && showNavigation))
                                    ) {
                                        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()) {
                                            DesktopHeader(
                                                mode = activeMode,
                                                query = sessionState.search.query,
                                                onQueryChanged = { sessionState.search.query = it },
                                                onOpenSources = {
                                                    focus.clearFocus()
                                                    switcherOpen = true
                                                },
                                                showSearch = showHeaderSearch,
                                                showSourceSwitcher = showSourceSwitcher,
                                                showActions = showHeaderActions,
                                                playbackControls = activeControls,
                                                onSearch = {
                                                    focus.clearFocus()
                                                    if (!tabletLayout) searchFocusRequest++
                                                    else if (sessionState.search.query.isNotBlank()) searchSubmitRequest++
                                                    rootTab = RootTab.SEARCH
                                                },
                                                account = account,
                                                onMessages = if (activeMode == AppMode.DOUYIN) ({ douyinInbox = DouyinInbox.MESSAGES }) else null,
                                                onNotices = if (activeMode == AppMode.DOUYIN) ({ douyinInbox = DouyinInbox.NOTICES }) else null,
                                                unreadNotices = unreadNotices,
                                                onAccount = {
                                                    val signedIn = account
                                                    when {
                                                        activeMode == AppMode.TVBOX -> managingSubscriptions = true
                                                        activeMode == AppMode.DOUYIN && signedIn?.profile?.lastPathSegment != null -> {
                                                            overlay = OverlayRoute.DouyinAuthor(
                                                                DyVideo(author = signedIn.name, authorId = signedIn.profile.lastPathSegment.orEmpty()),
                                                                followRequested = false, own = true
                                                            )
                                                        }
                                                        signedIn != null -> overlay = OverlayRoute.Account(activeMode, signedIn)
                                                        activeMode == AppMode.DOUYIN -> overlay = OverlayRoute.DouyinLogin
                                                        else -> loginMode = activeMode
                                                    }
                                                },
                                                compact = !tabletLayout
                                            )
                                        }
                                        if (!tabletLayout && showNavigation && !switcherOpen) {
                                            val tabPrefix = "${activeMode.sourceId}:"
                                            val tabs = desktopTabs.map { it.first }
                                            key(activeMode) {
                                                CompactNavigation(
                                                    tabs = tabs,
                                                    selectedIndex = desktopTabs.indexOfFirst { it.second },
                                                    onSelect = { desktopTabs[it].third() },
                                                    modifier = Modifier.matchParentSize(),
                                                    preferredTabs = if (activeMode == AppMode.DOUYIN) {
                                                        listOf(DouyinSubTab.RECOMMEND.label, DouyinSubTab.FOLLOWING.label)
                                                    } else emptyList(),
                                                    collectedTabs = tabs.map { it.title }.filterTo(mutableSetOf()) {
                                                        tabPrefix + it in settings.collectedCompactTabs
                                                    },
                                                    onToggleCollected = { title ->
                                                        val tabKey = tabPrefix + title
                                                        settingsStore.update { current ->
                                                            val collected = current.collectedCompactTabs
                                                            current.copy(collectedCompactTabs = if (tabKey in collected) {
                                                                collected - tabKey
                                                            } else {
                                                                collected + tabKey
                                                            })
                                                        }
                                                    },
                                                    playbackControls = activeControls
                                                )
                                            }
                                        }
                                    }
                                    if (showTabletChrome) {
                                        key(activeMode) {
                                            TabletNavigation(
                                                tabs = desktopTabs.map { it.first },
                                                selectedIndex = desktopTabs.indexOfFirst { it.second },
                                                onSelect = { desktopTabs[it].third() },
                                                dividerAfter = if (activeMode == AppMode.DOUYIN) setOf(0, 3, 5) else setOf(1),
                                                modifier = Modifier.align(Alignment.CenterStart)
                                                    .statusBarsPadding().navigationBarsPadding().padding(start = 10.dp)
                                                    .then(navigationInput),
                                                visible = showNavigation,
                                                playbackControls = activeControls
                                            )
                                        }
                                    }
                                    if (switcherOpen) {
                                        SourceSwitcher(
                                            sources = enabledSources,
                                            active = activeMode,
                                            onSelect = { mode ->
                                                switcherOpen = false
                                                if (mode != activeMode) {
                                                    sessionState.search.query = ""
                                                    activeMode = mode
                                                }
                                                rootTab = RootTab.HOME
                                            },
                                            onClose = { switcherOpen = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val requestedLogin = loginMode
            douyinInbox?.let { kind ->
                DouyinInboxDialog(
                    kind = kind,
                    repo = repo,
                    onLogin = {
                        douyinInbox = null
                        overlay = OverlayRoute.DouyinLogin
                    },
                    onOpenVideo = { id ->
                        val video = repo.dyVideo(id)
                        douyinInbox = null
                        overlay = OverlayRoute.DouyinSearchPlayer(video)
                    },
                    onDismiss = { douyinInbox = null }
                )
            }
            if (requestedLogin != null) {
                val onDismiss = { loginMode = null }
                val onSuccess = {
                    loginMode = null
                    accountRevision++
                    if (requestedLogin == AppMode.BILI) biliRefreshSignal++
                }
                when (requestedLogin) {
                    AppMode.BILI -> BiliQrLoginDialog(repo, onSuccess, onDismiss)
                    AppMode.TIKTOK -> TikTokLoginDialog(onDismiss = onDismiss, onLogin = onSuccess)
                    else -> PlatformQrLogin(requestedLogin, onDismiss, onSuccess)
                }
            }
            if (managingSubscriptions) {
                PlatformConfiguration(AppMode.TVBOX,
                    onDismiss = { managingSubscriptions = false },
                    onSaved = { subscriptionsRevision++ })
            }
            val release = updateNotice
            if (firstLaunchNotice) {
                val dismiss = {
                    settingsStore.markFirstLaunchNoticeHandled()
                    firstLaunchNotice = false
                    onFirstLaunchNoticeDismissed()
                }
                AlertDialog(
                    onDismissRequest = dismiss,
                    title = { Text("免费开源软件") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("MyDouyin Android 平板版是免费开源软件。如果你是通过任何渠道付费购买的，请立即申请退款。")
                            Text("欢迎到酷安关注项目作者。")
                        }
                    },
                    confirmButton = { TextButton(onClick = dismiss) { Text("我知道了") } },
                    dismissButton = {
                        TextButton(onClick = {
                            runCatching { uriHandler.openUri(DEVELOPER_COOLAPK_URL) }.onFailure {
                                Toast.makeText(context, "无法打开作者的酷安主页", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("前往酷安关注") }
                    }
                )
            } else if (release != null && overlay == OverlayRoute.None && !hasInnerFullScreenOverlay &&
                loginMode == null && !managingSubscriptions && douyinInbox == null
            ) {
                AlertDialog(
                    onDismissRequest = { updateNotice = null },
                    title = { Text("发现新版本 ${release.tag}") },
                    text = {
                        Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (release.changes.isEmpty()) Text("可在 GitHub 发布页查看版本详情并下载 APK。")
                            else release.changes.forEach { change -> Text("• $change") }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            runCatching { uriHandler.openUri(release.releaseUrl) }.onSuccess {
                                updateNotice = null
                            }.onFailure {
                                Toast.makeText(context, "无法打开 GitHub 发布页", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("查看发布") }
                    },
                    dismissButton = { TextButton(onClick = { updateNotice = null }) { Text("稍后") } }
                )
            }
        }
    }
}
