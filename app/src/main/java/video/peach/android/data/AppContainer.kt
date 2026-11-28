package video.peach.android.data

import kotlinx.coroutines.CoroutineScope
import java.io.File

interface AppContainer {
    val outgoing: CoroutineScope
    val database: PeachDatabase
    val preferences: Preferences
    val secrets: SessionStorage
    val appCacheDir: File
}
