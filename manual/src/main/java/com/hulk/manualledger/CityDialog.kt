package com.hulk.manualledger

import android.os.Build
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.view.WindowCompat

/** Host the full display in a non-floating window. Only controls consume system insets. */
@Composable
internal fun CityDialog(
    onDismissRequest: () -> Unit,
    darkIcons: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val parent = rememberCompositionContext()
    val host = LocalLifecycleOwner.current
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    val latestContent by rememberUpdatedState(content)
    DisposableEffect(context, parent, host, darkIcons) {
        val dialog = ComponentDialog(context, R.style.CityDialog)
        val window = requireNotNull(dialog.window)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 30) {
            window.attributes = window.attributes.apply {
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        dialog.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = latestDismiss()
        })
        val root = ComposeView(dialog.context).apply {
            setParentCompositionContext(parent)
            setContent {
                // ComponentDialog can stay resumed while the host activity is in the background.
                CompositionLocalProvider(
                    LocalLifecycleOwner provides host,
                    LocalOnBackPressedDispatcherOwner provides dialog,
                ) { latestContent() }
            }
        }
        dialog.setContentView(root)
        dialog.show()
        window.setLayout(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkIcons
        }
        onDispose {
            dialog.dismiss()
            root.disposeComposition()
        }
    }
}
