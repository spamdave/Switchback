package app.switchback.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** The prototype's top-centre toast: one message at a time, gone after 2.8 s. */
@Stable
class ToastState {
    var message by mutableStateOf("")
        private set
    var visible by mutableStateOf(false)
        internal set
    internal var serial by mutableIntStateOf(0)

    fun show(msg: String) {
        message = msg
        visible = true
        serial++
    }
}

@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    LaunchedEffect(state.serial) {
        if (state.visible) {
            delay(2800)
            state.visible = false
        }
    }
    Box(modifier.fillMaxWidth().padding(top = 12.dp, start = 12.dp, end = 12.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = state.visible,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
        ) {
            Text(
                state.message,
                Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .background(p.ink, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = p.bg, textAlign = TextAlign.Center),
            )
        }
    }
}
