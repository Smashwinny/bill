package com.hulk.manualledger

import android.os.Build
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Only the street dialog owns these changes. Never hide the ledger activity's system bars. */
@Composable
internal fun StreetImmersion(touring: Boolean, onPause: () -> Unit) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
    if (window != null) {
        DisposableEffect(window) {
            val statusColor = window.statusBarColor
            val navigationColor = window.navigationBarColor
            val statusContrast = Build.VERSION.SDK_INT >= 29 && window.isStatusBarContrastEnforced
            val navigationContrast = Build.VERSION.SDK_INT >= 29 && window.isNavigationBarContrastEnforced
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 29) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
            onDispose {
                window.statusBarColor = statusColor
                window.navigationBarColor = navigationColor
                if (Build.VERSION.SDK_INT >= 29) {
                    window.isStatusBarContrastEnforced = statusContrast
                    window.isNavigationBarContrastEnforced = navigationContrast
                }
            }
        }
        if (touring) {
            DisposableEffect(window, view) {
                val controller = WindowCompat.getInsetsController(window, view)
                val behavior = controller.systemBarsBehavior
                val insets = ViewCompat.getRootWindowInsets(view)
                val status = WindowInsetsCompat.Type.statusBars()
                val navigation = WindowInsetsCompat.Type.navigationBars()
                val restoreStatus = insets?.isVisible(status) != false
                val restoreNavigation = insets?.isVisible(navigation) != false
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(status or navigation)
                onDispose {
                    controller.systemBarsBehavior = behavior
                    if (restoreStatus) controller.show(status)
                    if (restoreNavigation) controller.show(navigation)
                }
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
