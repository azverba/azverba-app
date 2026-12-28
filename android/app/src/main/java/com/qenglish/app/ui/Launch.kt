package com.qenglish.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import org.json.JSONArray
import org.json.JSONObject

import com.qenglish.app.content.Question
import com.qenglish.app.store.StoreHealth

/** Minimum foreground time the centered launch portrait stays on screen. */
const val LAUNCH_HOLD_MS = 2000L

private const val LAUNCH_TICK_MS = 100L

/** Remaining launch-hold time, started at the first laid-out launch frame. */
class LaunchHoldState {
    var laidOut by mutableStateOf(false)
    var remainingMs by mutableLongStateOf(LAUNCH_HOLD_MS)
}

/**
 * Counts down [LAUNCH_HOLD_MS] in 100ms ticks from the first laid-out launch frame, only
 * while the activity is resumed, so the portrait is visibly shown for the hold rather than
 * the hold elapsing before the first frame. rememberSaveable carries the remaining time
 * across rotation (the countdown continues, never restarts); once zero, the launch screen
 * never replays on in-app navigation. Session restore runs independently of this gate.
 */
@Composable
fun rememberLaunchHoldState(): LaunchHoldState {
    val state =
        rememberSaveable(
            saver =
                listSaver(
                    save = { listOf(it.laidOut, it.remainingMs) },
                    restore = {
                        LaunchHoldState().apply {
                            laidOut = it[0] as Boolean
                            remainingMs = it[1] as Long
                        }
                    },
                )
        ) {
            LaunchHoldState()
        }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (state.laidOut && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
        LaunchedEffect(Unit) {
            while (state.remainingMs > 0) {
                kotlinx.coroutines.delay(LAUNCH_TICK_MS)
                state.remainingMs -= LAUNCH_TICK_MS
            }
        }
    }
    return state
}

