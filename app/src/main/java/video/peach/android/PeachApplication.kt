package video.peach.android

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import video.peach.android.data.*
import java.io.File

class PeachApplication : Application(), AppContainer {
    // 离开 Activity 后仍需完成一次观看上报和播放会话取消；不重放失败请求。
    override val outgoing = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override lateinit var database: PeachDatabase
    override lateinit var preferences: Preferences
    override lateinit var secrets: SecretStore
    override val appCacheDir: File get() = cacheDir

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(this, PeachDatabase::class.java, "peach-client.db").build()
        preferences = Preferences(this)
        secrets = SecretStore(this)
    }
}
