package app.switchback

import android.app.Application
import app.switchback.data.SwitchbackDatabase

class SwitchbackApp : Application() {
    val database: SwitchbackDatabase by lazy { SwitchbackDatabase.build(this) }
}
