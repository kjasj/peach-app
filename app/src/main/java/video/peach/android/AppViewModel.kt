package video.peach.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.*
import java.util.UUID

class AppViewModel(application: Application) : AndroidViewModel(application), AppActions {
    companion object {
        val POLLING_PAGES = ApiRoutes.pollingPages
    }
    private val app = application as AppContainer
    private val catalogRepo = CatalogRepository(RoomCatalogCacheStore(app.database.dao()))
    override val registry = ProtocolRegistry(application)
    private val mutable = MutableStateFlow(ScreenState())
    val state = mutable.asStateFlow()
    override var client: PeachClient? = null
        private set
    private var loading: Job? = null
    private var polling: Job? = null
    private var detailLoading: Job? = null
    private var organizePreview: JSONObject? = null
    private val history = ArrayDeque<ScreenState>()
    init {
        viewModelScope.launch {
            val profiles = app.preferences.servers()
            val prefs = app.preferences.readAppPreferences()
            mutable.update {
                it.copy(
                    ready = true,
                    profiles = profiles,
                    theme = prefs.theme,
                    boost = prefs.boost,
                    fixedSpeed = prefs.fixedSpeed
                )
            }
            profiles.firstOrNull { it.id == prefs.activeServerId }?.let { connect(it, null) }
        }
    }
    override fun connect(profile: ServerProfile, password: String?) {
        if (mutable.value.writing) { error("正在提交服务器操作，请完成后切换连接"); return }
        loading?.cancel(); polling?.cancel(); detailLoading?.cancel()
        mutable.update { it.copy(busy = true, error = null) }
        loading = viewModelScope.launch {
            try {
                val candidate = PeachClient(profile, app.secrets)
                candidate.get(ApiRoutes.HEALTHZ)
                if (password != null) candidate.login(password) else candidate.get(ApiRoutes.LIBRARIES)
                val profiles = mutable.value.profiles.filterNot { it.id == profile.id } + profile
                app.preferences.saveServers(profiles); app.preferences.setActiveServer(profile.id)
                client = candidate
                history.clear()
                organizePreview = null
                mutable.update { it.copy(connected = profile, profiles = profiles, busy = false, error = null, item = null, actionResult = null, query = emptyMap(), page = ApiRoutes.ITEMS, group = "library", section = "home", payload = null, loadedCount = 0, nextOffset = null, canGoBack = false) }
                refresh()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutable.update { it.copy(busy = false, error = error.localizedMessage ?: "无法连接服务器") }
            }
        }
    }
    override fun buildProfile(name: String, address: String, ca: String, id: String?): ServerProfile =
        profile(name, address, ca, id)

    fun profile(name: String, address: String, ca: String, id: String? = null): ServerProfile {
        val normalized = PeachClient.normalizeAddress(address)
        val identity = id?.takeIf { existing -> mutable.value.profiles.any { it.id == existing && it.url == normalized } } ?: UUID.randomUUID().toString()
        return ServerProfile(identity, name.ifBlank { "我的 Peach" }, normalized, ca)
    }
    override fun forget(profile: ServerProfile) {
        if (mutable.value.writing) { error("正在提交服务器操作，请完成后移除连接"); return }
        viewModelScope.launch {
            if (mutable.value.connected?.id == profile.id) disconnect()
            app.secrets.write("cookies:${profile.id}", "")
            catalogRepo.clearServerData(profile.id, includePositions = true)
            val profiles = mutable.value.profiles.filterNot { it.id == profile.id }
            app.preferences.saveServers(profiles); mutable.update { it.copy(profiles = profiles) }
        }
    }
    fun disconnect() {
        if (mutable.value.writing) { error("正在提交服务器操作，请完成后退出连接"); return }
        loading?.cancel(); polling?.cancel(); detailLoading?.cancel(); client = null; organizePreview = null
        history.clear()
        mutable.update { it.copy(connected = null, payload = null, item = null, actionResult = null, busy = false, error = null, canGoBack = false) }
        viewModelScope.launch { app.preferences.setActiveServer("") }
    }
    override fun logout() {
        if (mutable.value.writing) { error("正在提交服务器操作，请完成后退出登录"); return }
        val profileId = mutable.value.connected?.id
        client?.logout(); disconnect()
        if (profileId != null) {
            viewModelScope.launch { catalogRepo.clearServerData(profileId) }
        }
    }
    override fun selectSection(key: String) = select(key)

    fun select(key: String) {
        val section = (AppNavigation.primary + AppNavigation.extras).firstOrNull { it.key == key } ?: AppNavigation.primary.first()
        history.clear()
        navigate(section.path, section.query, section = section.key, remember = false)
        if (key == "immerse") mutable.update { it.copy(wall = true) }
    }
    override fun openRoute(path: String, query: Map<String, String>, section: String?) =
        navigate(path, query, section = section ?: AppNavigation.infer(path, query))

    fun navigate(path: String, query: Map<String, String> = emptyMap(), group: String = registry.get(path)?.group ?: mutable.value.group, section: String = AppNavigation.infer(path, query), remember: Boolean = true) {
        detailLoading?.cancel()
        if (remember && (mutable.value.page != path || mutable.value.query != query || mutable.value.item != null)) {
            if (history.size >= 40) history.removeFirst()
            history.addLast(mutable.value.copy(busy = false, error = null, actionResult = null))
        }
        mutable.update { it.copy(page = path, query = query, group = group, section = section, item = null, payload = null, error = null, actionResult = null, wall = false, loadedCount = 0, nextOffset = null, moreError = null, canGoBack = history.isNotEmpty()) }
        refresh()
    }
    fun back() {
        if (mutable.value.item != null) { closeItem(); return }
        val previous = history.removeLastOrNull() ?: return
        loading?.cancel(); polling?.cancel(); detailLoading?.cancel()
        val current = mutable.value
        mutable.value = previous.copy(canGoBack = history.isNotEmpty(), listGeneration = current.listGeneration + 1,
            theme = current.theme, boost = current.boost, fixedSpeed = current.fixedSpeed, writing = current.writing)
        if (previous.payload == null) refresh()
        else if (previous.page in POLLING_PAGES) client?.let { startPolling(it, previous.page, previous.query) }
    }
    override fun loadNext() {
        val current = mutable.value
        val offset = current.nextOffset ?: return
        if (current.busy || current.stale) return
        refresh(current.query + ("offset" to offset.toString()), append = true)
    }
    override fun refreshPage() = refresh()
    override fun applyQuery(query: Map<String, String>) = refresh(query)
    fun refresh(query: Map<String, String> = mutable.value.query, append: Boolean = false) {
        val api = client ?: return
        loading?.cancel(); polling?.cancel()
        val page = mutable.value.page
        val previous = mutable.value.payload
        val supportsLimit = registry.get(page)?.fields?.any { it.key == "limit" } == true
        val requestQuery = if (supportsLimit) mapOf("limit" to "60") + query else query
        mutable.update { it.copy(busy = true, error = null, moreError = null, query = if (append) it.query else requestQuery - "offset", stale = false, listGeneration = it.listGeneration + if (append) 0 else 1) }
        loading = viewModelScope.launch {
            val outcome = catalogRepo.loadPage(api, page, query, append, previous, supportsLimit)
            if (client !== api || mutable.value.page != page) return@launch
            when (outcome) {
                is PageLoadOutcome.Success -> {
                    if (outcome.earlyReturn) {
                        mutable.update { it.copy(payload = outcome.payload, busy = false) }
                    } else {
                        mutable.update { it.copy(payload = outcome.payload, busy = false, loadedCount = outcome.loadedCount, nextOffset = outcome.nextOffset) }
                        if (page in POLLING_PAGES) startPolling(api, page, query)
                    }
                }
                is PageLoadOutcome.AppendFailure -> {
                    mutable.update { it.copy(busy = false, moreError = outcome.message) }
                }
                is PageLoadOutcome.InitialFailure -> {
                    mutable.update {
                        it.copy(
                            busy = false,
                            payload = outcome.cachedPayload,
                            loadedCount = outcome.loadedCount,
                            nextOffset = outcome.nextOffset,
                            stale = outcome.stale,
                            error = outcome.message
                        )
                    }
                }
            }
        }
    }
    private fun startPolling(api: PeachClient, page: String, query: Map<String, String>) {
        polling = viewModelScope.launch {
            while (client === api && mutable.value.page == page) {
                delay(5000)
                try { val result = api.get(page, query); mutable.update { it.copy(payload = result, error = null) } }
                catch (error: Exception) { if (error is CancellationException) throw error; mutable.update { it.copy(error = error.localizedMessage) }; break }
            }
        }
    }
    override fun openItem(item: JSONObject) {
        val api = client ?: return
        detailLoading?.cancel()
        mutable.update { it.copy(item = item, busy = true, error = null) }
        detailLoading = viewModelScope.launch {
            try {
                val detail = catalogRepo.loadItemDetail(api, item.text("id"))
                if (client !== api) return@launch
                mutable.update { it.copy(item = detail, busy = false) }
            } catch (error: Exception) { if (error is CancellationException) throw error; mutable.update { it.copy(busy = false, error = error.localizedMessage) } }
        }
    }
    override fun closeItem() { detailLoading?.cancel(); mutable.update { it.copy(item = null, busy = false) } }
    override suspend fun loadFilterFacets(baseQuery: Map<String, String>): FilterFacets =
        client?.let { catalogRepo.fetchFilterFacets(it, baseQuery) } ?: FilterFacets()
    override suspend fun loadPlaylists(): List<JSONObject> =
        client?.let { catalogRepo.fetchPlaylists(it) } ?: emptyList()
    override fun sendAction(endpoint: Endpoint, body: JSONObject, after: (JSONObject) -> Unit) = send(endpoint, body, after)
    fun send(endpoint: Endpoint, body: JSONObject, after: (JSONObject) -> Unit = {}) {
        val api = client ?: return
        if (mutable.value.writing) return
        mutable.update { it.copy(writing = true, error = null, actionResult = null) }
        viewModelScope.launch {
            try {
                val result = api.post(endpoint.path, body)
                if (endpoint.path == ApiRoutes.ORGANIZE_PREVIEW) organizePreview = JSONObject(body.toString())
                val review = endpoint.path.endsWith("/preview") || result.has("rows") || result.has("plan") || result.has("changes")
                mutable.update { it.copy(writing = false, actionResult = if (review) result else null, notice = "服务器已接受操作；后台任务进度可在任务中心查看") }
                after(result)
                if (mutable.value.item == null) refresh()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutable.update { it.copy(writing = false, error = error.localizedMessage ?: "操作失败") }
            }
        }
    }
    fun dismissNotice() { mutable.update { it.copy(notice = null) } }
    fun dismissResult() { mutable.update { it.copy(actionResult = null) } }
    override fun actionSeed(endpoint: Endpoint, seed: JSONObject?): JSONObject? =
        if (endpoint.path == ApiRoutes.ORGANIZE_APPLY) organizePreview?.let { JSONObject(it.toString()).put("confirm", false) } ?: seed else seed
    fun background() { polling?.cancel() }
    fun foreground() { if (client != null && mutable.value.payload != null) refresh() }
    override fun reportError(text: String) = error(text)
    fun error(text: String) { mutable.update { it.copy(error = text) } }
    override fun toggleWall() { mutable.update { it.copy(wall = !it.wall) } }
    override fun updateTheme(theme: String) = preferences(theme = theme)
    override fun updateBoost(boost: Float) = preferences(boost = boost)
    fun syncFixedSpeed(speed: Float) {
        if (mutable.value.fixedSpeed != speed) {
            mutable.update { it.copy(fixedSpeed = speed) }
        }
    }
    fun preferences(theme: String = mutable.value.theme, boost: Float = mutable.value.boost, speed: Float = mutable.value.fixedSpeed) {
        val current = mutable.value
        mutable.update { it.copy(theme = theme, boost = boost, fixedSpeed = speed) }
        viewModelScope.launch {
            if (theme != current.theme) app.preferences.setTheme(theme)
            if (boost != current.boost) app.preferences.setBoost(boost)
            if (speed != current.fixedSpeed) app.preferences.setFixedSpeed(speed)
        }
    }
}
