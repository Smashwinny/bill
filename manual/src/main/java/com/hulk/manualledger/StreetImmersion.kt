package com.hulk.manualledger

import android.opengl.GLSurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@Composable
internal fun StreetImmersion(
    touring: Boolean, surface: GLSurfaceView?,
    onForeground: (Boolean) -> Unit, onPause: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestForeground by rememberUpdatedState(onForeground)
    DisposableEffect(lifecycle, surface) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    latestForeground(false)
                    surface?.onPause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    surface?.onResume()
                    surface?.requestRender()
                    latestForeground(true)
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    if (touring) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), contentAlignment = Alignment.TopEnd) {
            IconButton(
                onClick = onPause,
                modifier = Modifier.size(48.dp).testTag("street-pause"),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color(0x80152535), contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Rounded.Pause, contentDescription = "暂停漫游", modifier = Modifier.size(22.dp))
            }
        }
    }
}
