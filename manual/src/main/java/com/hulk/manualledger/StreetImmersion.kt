package com.hulk.manualledger

import android.opengl.GLSurfaceView
import android.os.Build
import android.view.WindowManager.LayoutParams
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@Composable
internal fun StreetImmersion(touring: Boolean, surface: GLSurfaceView?, onPause: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestTouring by rememberUpdatedState(touring)
    val latestPause by rememberUpdatedState(onPause)
    DisposableEffect(lifecycle, surface) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (latestTouring) latestPause()
                    surface?.onPause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    surface?.onResume()
                    surface?.requestRender()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // The dialog owns this window for its entire lifetime. Keep system icons visible,
    // and inset only the controls so the street runs underneath both bars.
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
    if (window != null) {
        LaunchedEffect(window) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.attributes = window.attributes.apply {
                width = LayoutParams.MATCH_PARENT
                height = LayoutParams.MATCH_PARENT
                flags = flags or LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or LayoutParams.FLAG_LAYOUT_IN_SCREEN
                if (Build.VERSION.SDK_INT >= 30) {
                    setFitInsetsTypes(0)
                    layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (Build.VERSION.SDK_INT >= 28) {
                    layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 29) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
        }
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
