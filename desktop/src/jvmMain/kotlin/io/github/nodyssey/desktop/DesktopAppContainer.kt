package io.github.nodyssey.desktop

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.AppDns
import io.github.nodyssey.core.net.AppProxyAuthenticator
import io.github.nodyssey.core.net.AppProxySelector
import io.github.nodyssey.core.net.AppSocksAuthenticator
import io.github.nodyssey.core.net.DynamicSignTransport
import io.github.nodyssey.core.net.LiveProxyConfig
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.AppCacheStore
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AwardRepository
import io.github.nodyssey.data.BackgroundAlertChecker
import io.github.nodyssey.data.CategoryRepository
import io.github.nodyssey.data.CollectedPostMetaStore
import io.github.nodyssey.data.CommunityRepository
import io.github.nodyssey.data.CreditRepository
import io.github.nodyssey.data.FollowRepository
import io.github.nodyssey.data.MessageRepository
import io.github.nodyssey.data.NetworkAssetsRepository
import io.github.nodyssey.data.NetworkAwardRepository
import io.github.nodyssey.data.NetworkCommunityRepository
import io.github.nodyssey.data.NetworkCreditRepository
import io.github.nodyssey.data.NetworkFollowRepository
import io.github.nodyssey.data.NetworkMessageRepository
import io.github.nodyssey.data.NetworkPostDataSource
import io.github.nodyssey.data.NetworkProfileRepository
import io.github.nodyssey.data.NetworkRulingRepository
import io.github.nodyssey.data.NetworkSearchRepository
import io.github.nodyssey.data.NetworkStardustRepository
import io.github.nodyssey.data.NetworkTermsRepository
import io.github.nodyssey.data.NetworkUserSpaceRepository
import io.github.nodyssey.data.NetworkVoteRepository
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.OfflineFirstPostRepository
import io.github.nodyssey.data.OfflineLibrary
import io.github.nodyssey.data.OfflineThreadReader
import io.github.nodyssey.data.PostCollectionWriter
import io.github.nodyssey.data.PostReactionWriter
import io.github.nodyssey.data.PostRepository
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.ReadingPositionStore
import io.github.nodyssey.data.RoomCollectedPostMetaStore
import io.github.nodyssey.data.RoomReadingPositionStore
import io.github.nodyssey.data.RulingRepository
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.StardustRepository
import io.github.nodyssey.data.TermsRepository
import io.github.nodyssey.data.TitleKeywordStore
import io.github.nodyssey.data.TrackedThreadStore
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.data.UserSpaceRepository
import io.github.nodyssey.data.VoteRepository
import io.github.nodyssey.data.account.AccountSettingsRepository
import io.github.nodyssey.data.account.NetworkAccountSettingsRepository
import io.github.nodyssey.data.composer.CommentComposerRepository
import io.github.nodyssey.data.composer.DefaultCommentComposerRepository
import io.github.nodyssey.data.composer.DefaultPostComposerRepository
import io.github.nodyssey.data.composer.DefaultPostEditor
import io.github.nodyssey.data.composer.ImageHostUploader
import io.github.nodyssey.data.composer.ImagePreparer
import io.github.nodyssey.data.composer.ImageUploader
import io.github.nodyssey.data.composer.PostComposerRepository
import io.github.nodyssey.data.composer.PostEditor
import io.github.nodyssey.data.diagnostics.AppIdentity
import io.github.nodyssey.data.diagnostics.BrowserIdentities
import io.github.nodyssey.data.diagnostics.DeviceIdentity
import io.github.nodyssey.data.diagnostics.NetworkDiagnostics
import io.github.nodyssey.data.diagnostics.NetworkTransport
import io.github.nodyssey.data.diagnostics.OkHttpNetworkDiagnostics
import io.github.nodyssey.data.diagnostics.SessionSummary
import io.github.nodyssey.platform.NetworkSnapshot
import io.github.nodyssey.core.net.dnsOverHttpsResolvers
import io.github.nodyssey.data.dns.DataStoreDohSettings
import io.github.nodyssey.data.dns.DohCapabilities
import io.github.nodyssey.data.dns.OkHttpDnsResolutionTester
import io.github.nodyssey.data.dns.DohSupport
import io.github.nodyssey.data.imagehost.DataStoreImageHostSettings
import io.github.nodyssey.data.imagehost.DefaultImageHostRepository
import io.github.nodyssey.data.imagehost.ImageHostRepository
import io.github.nodyssey.data.local.NODESEEK_MIGRATIONS
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.nodyssey.data.local.databaseFileName
import io.github.nodyssey.data.offline.OfflineSettingsStore
import io.github.nodyssey.data.offline.OkHttpOfflineImageSource
import io.github.nodyssey.data.offline.RoomOfflineLibrary
import io.github.nodyssey.data.proxy.DataStoreProxySettings
import io.github.nodyssey.data.proxy.NetworkProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxyClientKind
import io.github.nodyssey.data.proxy.ProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxySettings
import io.github.nodyssey.data.session.AccountSignOut
import io.github.nodyssey.data.session.DefaultAccountSignOut
import io.github.nodyssey.data.session.NodeSeekSignInRepository
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.session.SignInRepository
import io.github.nodyssey.data.settings.ReportCompareStore
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.data.sticker.GitHubStickerSource
import io.github.nodyssey.data.sticker.StickerLibrary
import io.github.nodyssey.data.update.AppUpdateRepository
import io.github.nodyssey.data.update.DefaultAppUpdateRepository
import io.github.nodyssey.di.AppContainer
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.AppVersion
import io.github.plaza.core.crash.CrashReportStore
import io.github.plaza.core.net.BrowserHeadersInterceptor
import io.github.plaza.core.net.CookieScrubbingTransport
import io.github.plaza.core.net.CrossOriginRefererInterceptor
import io.github.plaza.core.net.OkHttpTransport
import io.github.plaza.core.net.RetryingTransport
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteHtmlClient
import io.github.plaza.core.net.UserAgent
import io.github.plaza.core.runCatchingExceptCancellation
import io.github.plaza.core.update.ApkInstaller
import io.github.plaza.core.update.UpdateManifestSource
import io.github.plaza.core.update.isPreReleaseVersionName
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath

internal class DesktopAppContainer(
    private val directory: Path,
    override val userAgent: UserAgent,
    override val appVersion: AppVersion,
    override val dispatchers: AppDispatchers = AppDispatchers(),
    override val clock: AppClock = AppClock.System,
) : AppContainer, AutoCloseable {
    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    val cookies = DesktopCookies(directory.resolve("session.dat"))
    private val sessionCookies = SessionCookies(NodeSeekSite.CONFIG, cookies)
    private val connectionPool = ConnectionPool()
    private val databaseDelegate = lazy {
        Room.databaseBuilder<NodeSeekDatabase>(directory.resolve(databaseFileName(ActiveSite.current)).toString())
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(dispatchers.io)
            .addMigrations(*NODESEEK_MIGRATIONS)
            .build()
    }
    private val database by databaseDelegate

    private fun createPreferenceDataStore(name: String) =
        PreferenceDataStoreFactory.createWithPath(scope = appScope) {
            directory.resolve("$name.preferences_pb").toString().toPath()
        }

    override val proxySettings: ProxySettings by lazy {
        DataStoreProxySettings(createPreferenceDataStore("proxy"), WindowsSecretCipher)
    }
    private val liveProxyConfig by lazy { LiveProxyConfig(appScope, proxySettings.config, connectionPool::evictAll) }
    override val proxyConnectionTester: ProxyConnectionTester by lazy { NetworkProxyConnectionTester(jsonClient) }
    private val dohSettings by lazy { DataStoreDohSettings(createPreferenceDataStore("dns")) }
    private val dohClient by lazy { clientBuilder(ProxyClientKind.FORUM).build() }
    private val appDns by lazy {
        AppDns(appScope, dohSettings.config, dnsOverHttpsResolvers { dohClient },
            onResolverChanged = connectionPool::evictAll, clock = clock)
    }
    override val doh: DohSupport by lazy {
        DohSupport(
            settings = dohSettings,
            tester = OkHttpDnsResolutionTester(
                dns = { appDns },
                host = NodeSeekSite.BASE_URL.toHttpUrl().host,
                dispatchers = dispatchers,
                clock = clock,
            ),
            capabilities = DohCapabilities(true, true, true),
        )
    }
    override val networkDiagnostics: NetworkDiagnostics by lazy {
        OkHttpNetworkDiagnostics(
            forumClient = { forumClient },
            updatesClient = { thirdPartyClient },
            updatesUrl = "https://api.github.com/repos/kirafishy/nodyssey-pc",
            proxyConfig = proxySettings.config,
            dohConfig = dohSettings.config,
            device = DeviceIdentity(System.getProperty("os.arch"), System.getProperty("os.name") + " " + System.getProperty("os.version")),
            appVersion = appVersion.name,
            network = {
                NetworkSnapshot(
                    transport = if (windowsWifiConnected()) NetworkTransport.WIFI else NetworkTransport.OTHER,
                    vpnActive = false,
                    metered = false,
                )
            },
            browsers = { BrowserIdentities(customTabs = null, default = null) },
            session = {
                val state = sessionRepository.peek()
                SessionSummary(state.isSignedIn, state.hasClearance, sessionCookies.cookieNames(),
                    AppIdentity("Chromium", "jcef").takeIf { userAgent.isWebViewDefault })
            },
            dispatchers = dispatchers,
        )
    }

    private fun clientBuilder(kind: ProxyClientKind): OkHttpClient.Builder =
        OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .proxySelector(AppProxySelector(liveProxyConfig, kind))
            .proxyAuthenticator(AppProxyAuthenticator(liveProxyConfig))

    private val forumClient by lazy {
        clientBuilder(ProxyClientKind.FORUM)
            .dns(appDns)
            .cookieJar(cookies)
            .addInterceptor(BrowserHeadersInterceptor(userAgent.value, Locale.getDefault().toLanguageTag(), NodeSeekSite.BASE_URL))
            .addNetworkInterceptor(CrossOriginRefererInterceptor())
            .build()
    }
    val imageContentClient by lazy { forumClient }
    private val thirdPartyClient by lazy {
        clientBuilder(ProxyClientKind.THIRD_PARTY).dns(appDns).callTimeout(60, TimeUnit.SECONDS).build()
    }
    private val thirdPartyTransport by lazy { OkHttpTransport(thirdPartyClient) }
    private val transport by lazy {
        RetryingTransport(
            DynamicSignTransport(CookieScrubbingTransport(OkHttpTransport(forumClient), sessionCookies), userAgent.value),
        )
    }
    private val htmlClient by lazy { SiteHtmlClient(transport, dispatchers, NodeSeekSite.CONFIG) }
    private val jsonClient by lazy { NodeSeekJsonClient(transport, dispatchers) }
    private val remotePosts by lazy { NetworkPostDataSource(htmlClient, dispatchers, clock) }
    val backgroundAlerts by lazy {
        BackgroundAlertChecker(
            loadList = { sort, page -> remotePosts.loadList(categorySlug = null, page = page, sort = sort).posts },
            keywords = titleKeywordStore,
            tracked = trackedThreadStore,
            settings = settingsRepository,
        )
    }
    val offlineFiles = DesktopOfflineFiles(directory.resolve("offline").resolve("images"))
    private val offlineScheduler = DesktopOfflineScheduler(
        appScope,
        library = { offlineLibrary },
        session = { sessionRepository },
        userSpace = { userSpaceRepository },
    )

    init {
        java.net.Authenticator.setDefault(AppSocksAuthenticator(liveProxyConfig))
    }

    fun startBackgroundWork() {
        offlineScheduler.resumeDownloads()
        offlineScheduler.ensureMaintenance()
    }

    override val postRepository: PostRepository by lazy {
        OfflineFirstPostRepository(
            database,
            remotePosts,
            clock,
            PostReactionWriter(jsonClient),
            settingsRepository.showBlockedContent,
            PostCollectionWriter(jsonClient),
            settingsRepository.settings.map { it.readHistoryLimit }.distinctUntilChanged(),
            offlineLibrary as? OfflineThreadReader,
            collectedPostMetaStore,
        )
    }

    override val collectedPostMetaStore: CollectedPostMetaStore by lazy {
        RoomCollectedPostMetaStore(database.collectedPostMetaDao(), clock)
    }

    override val userNoteStore: UserNoteStore by lazy { UserNoteStore(database.userNoteDao(), clock) }
    override val titleKeywordStore: TitleKeywordStore by lazy { TitleKeywordStore(database.titleKeywordDao(), clock) }
    override val trackedThreadStore: TrackedThreadStore by lazy { TrackedThreadStore(database.trackedThreadDao(), clock) }

    override val readingPositionStore: ReadingPositionStore by lazy {
        RoomReadingPositionStore(database.readingPositionDao(), clock)
    }

    override val categoryRepository: CategoryRepository by lazy {
        CategoryRepository(jsonClient, database.boardDao(), clock)
    }

    override val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(
            dataStore = createPreferenceDataStore("settings"),
            devChannelDefault = isPreReleaseVersionName(appVersion.name),
        )
    }

    override val reportCompareStore: ReportCompareStore get() = settingsRepository.reportCompare

    override val notificationRepository: NotificationRepository by lazy { NotificationRepository(jsonClient) }

    override val messageRepository: MessageRepository by lazy {
        NetworkMessageRepository(jsonClient) {
            runCatchingExceptCancellation { profileRepository.profile().uid }.getOrNull()
        }
    }

    override val profileRepository: ProfileRepository by lazy {
        NetworkProfileRepository(
            htmlSource = htmlClient,
            jsonSource = jsonClient,
            profileDao = database.profileDao(),
            currentSessionFingerprint = { sessionRepository.state.value.fingerprint },
            isSignedIn = { sessionRepository.state.value.isSignedIn },
            clock = clock,
        )
    }

    override val searchRepository: SearchRepository by lazy {
        NetworkSearchRepository(jsonClient, htmlClient, dispatchers)
    }

    override val postComposerRepository: PostComposerRepository by lazy {
        DefaultPostComposerRepository(createPreferenceDataStore("post-composer"), transport, dispatchers, clock)
    }

    override val accountSettingsRepository: AccountSettingsRepository by lazy {
        NetworkAccountSettingsRepository(
            jsonApi = jsonClient,
            multipartWriteSource = jsonClient,
            htmlSource = htmlClient,
            profileRepository = profileRepository,
        )
    }

    override val userSpaceRepository: UserSpaceRepository by lazy {
        NetworkUserSpaceRepository(jsonClient, dispatchers)
    }

    override val offlineLibrary: OfflineLibrary by lazy {
        RoomOfflineLibrary(
            dao = database.offlineDao(),
            remote = remotePosts,
            files = offlineFiles,
            images = OkHttpOfflineImageSource({ imageContentClient }, dispatchers),
            collectedMeta = collectedPostMetaStore,
            settingsStore = OfflineSettingsStore(createPreferenceDataStore("offline")),
            scheduler = offlineScheduler,
            clock = clock,
            dispatchers = dispatchers,
        )
    }

    override val assetsRepository: AssetsRepository by lazy {
        NetworkAssetsRepository(profileRepository, creditRepository, jsonClient, dispatchers, clock)
    }

    override val creditRepository: CreditRepository by lazy { NetworkCreditRepository(jsonClient, dispatchers) }

    override val stardustRepository: StardustRepository by lazy { NetworkStardustRepository(jsonClient, dispatchers) }

    override val awardRepository: AwardRepository by lazy { NetworkAwardRepository(htmlClient, dispatchers) }

    override val communityRepository: CommunityRepository by lazy { NetworkCommunityRepository(htmlClient, dispatchers) }

    override val termsRepository: TermsRepository by lazy { NetworkTermsRepository(htmlClient) }

    override val followRepository: FollowRepository by lazy {
        NetworkFollowRepository(jsonClient, dispatchers) { sessionRepository.state.value.isSignedIn }
    }

    override val voteRepository: VoteRepository by lazy { NetworkVoteRepository(jsonClient) }

    override val rulingRepository: RulingRepository by lazy { NetworkRulingRepository(jsonClient, dispatchers) }

    override val commentComposerRepository: CommentComposerRepository by lazy {
        DefaultCommentComposerRepository(
            createPreferenceDataStore("comment-composer"),
            transport,
            dispatchers,
            clock,
            postRepository::noteOwnReplyPublished,
        )
    }

    override val postEditor: PostEditor by lazy {
        DefaultPostEditor(
            remote = remotePosts,
            posts = postComposerRepository,
            comments = commentComposerRepository,
            threads = postRepository::extendThread,
        )
    }

    override val imageHostRepository: ImageHostRepository by lazy {
        DefaultImageHostRepository(
            settings = DataStoreImageHostSettings(createPreferenceDataStore("imagehost"), WindowsSecretCipher),
            http = thirdPartyTransport,
            dispatchers = dispatchers,
        )
    }

    override val imageUploader: ImageUploader by lazy {
        ImageHostUploader(repository = imageHostRepository, preparer = imagePreparer)
    }

    private val imagePreparer: ImagePreparer by lazy { DesktopImagePreparer(dispatchers) }

    override val stickerLibrary: StickerLibrary by lazy {
        val thirdParty = thirdPartyTransport
        StickerLibrary(
            dao = database.stickerDao(),
            github = GitHubStickerSource(thirdParty, dispatchers),
            settingsStore = settingsRepository.stickerSettings,
            imageHost = imageHostRepository,
            preparer = imagePreparer,
            http = thirdParty,
            dispatchers = dispatchers,
            clock = clock,
            scope = appScope,
        )
    }

    override val sessionRepository: SessionRepository by lazy { SessionRepository(sessionCookies) }

    override val accountSignOut: AccountSignOut by lazy {
        DefaultAccountSignOut(
            posts = postRepository,
            profiles = profileRepository,
            offline = offlineLibrary,
            postDrafts = postComposerRepository,
            commentDrafts = commentComposerRepository,
            settings = settingsRepository,
            session = sessionRepository,
        )
    }

    override val signInRepository: SignInRepository by lazy { NodeSeekSignInRepository(jsonClient) }


    override val appUpdateRepository: AppUpdateRepository by lazy {
        DefaultAppUpdateRepository(
            source = UpdateManifestSource(
                okHttpClient = thirdPartyClient,
                dispatchers = dispatchers,
                userAgent = "NodysseyPC/${appVersion.name}",
                manifestBaseUrl = "https://kirafishy.github.io/nodyssey-pc/",
                repository = "kirafishy/nodyssey-pc",
            ),
            store = settingsRepository,
            clock = clock,
            dispatchers = dispatchers,
            scope = appScope,
            currentVersionName = appVersion.name,
            downloadDirectory = directory.resolve("cache").resolve("updates").toFile(),
            assetExtension = "msi",
        )
    }
    override val apkInstaller: ApkInstaller = DesktopInstaller
    override val crashReportStore: CrashReportStore = DesktopCrashReports(directory.resolve("crash.txt"), dispatchers)
    override val appCacheStore: AppCacheStore = DesktopAppCache(directory.resolve("cache"), dispatchers)

    override fun close() {
        runBlocking { appScope.coroutineContext[Job]?.cancelAndJoin() }
        if (databaseDelegate.isInitialized()) database.close()
        connectionPool.evictAll()
    }
}
