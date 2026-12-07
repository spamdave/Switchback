package app.switchback.settings

import app.switchback.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class Sharing(val key: String) {
    /** Not chosen yet: the first-launch privacy screen shows. */
    Unset("unset"),
    None("none"),
    All("all"),
    Ask("ask");

    companion object {
        fun from(k: String) = entries.firstOrNull { it.key == k } ?: Unset
    }
}

data class PrivacyState(val sharing: Sharing, val research: Boolean, val usageStats: Boolean)

/** The person's privacy choices, kept in settings and observable by every screen. */
class Privacy(private val prefs: Prefs) {
    private val _state = MutableStateFlow(PrivacyState(Sharing.from(prefs.sharing), prefs.research, prefs.usageStats))
    val state: StateFlow<PrivacyState> = _state

    fun setSharing(s: Sharing) {
        prefs.sharing = s.key
        _state.update { it.copy(sharing = s) }
    }

    fun setResearch(on: Boolean) {
        prefs.research = on
        _state.update { it.copy(research = on) }
    }

    fun setUsageStats(on: Boolean) {
        prefs.usageStats = on
        _state.update { it.copy(usageStats = on) }
    }
}
