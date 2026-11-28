package video.peach.android.data

import org.json.JSONObject

data class ScreenState(
    val ready: Boolean = false,
    val profiles: List<ServerProfile> = emptyList(),
    val connected: ServerProfile? = null,
    val group: String = "library",
    val page: String = ApiRoutes.ITEMS,
    val query: Map<String, String> = emptyMap(),
    val payload: JSONObject? = null,
    val busy: Boolean = false,
    val writing: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val theme: String = "system",
    val boost: Float = 2f,
    val fixedSpeed: Float = 1f,
    val stale: Boolean = false,
    val item: JSONObject? = null,
    val actionResult: JSONObject? = null,
    val wall: Boolean = false,
    val section: String = "home",
    val loadedCount: Int = 0,
    val nextOffset: Int? = null,
    val moreError: String? = null,
    val listGeneration: Int = 0,
    val canGoBack: Boolean = false
)

interface AppActions {
    val registry: ProtocolRegistry
    val client: PeachClient?
    fun connect(profile: ServerProfile, password: String?)
    fun buildProfile(name: String, address: String, ca: String, id: String? = null): ServerProfile
    fun forget(profile: ServerProfile)
    fun logout()
    fun selectSection(key: String)
    fun openRoute(path: String, query: Map<String, String> = emptyMap(), section: String? = null)
    fun loadNext()
    fun refreshPage()
    fun applyQuery(query: Map<String, String>)
    fun openItem(item: JSONObject)
    fun closeItem()
    fun sendAction(endpoint: Endpoint, body: JSONObject, after: (JSONObject) -> Unit = {})
    fun actionSeed(endpoint: Endpoint, seed: JSONObject?): JSONObject?
    fun toggleWall()
    fun reportError(text: String)
    fun updateTheme(theme: String)
    fun updateBoost(boost: Float)
    suspend fun loadFilterFacets(baseQuery: Map<String, String>): FilterFacets
    suspend fun loadPlaylists(): List<JSONObject>
}
