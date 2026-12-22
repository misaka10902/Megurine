/*
 * Copyright 2026 Megurine
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package moe.megurine.music.ui.player
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.platform.LocalConfiguration
import moe.megurine.music.ui.utils.WindowFocusState

@Composable
internal fun SystemBarsVisibilityEffect(
    activity: Activity?,
    hidden: Boolean,
    navigationBarHidden: Boolean = false,
) {
    val window = activity?.window
    val controller = remember(window) {
        window?.let { WindowCompat.getInsetsController(it, it.decorView) }
    }
    val originalBehavior = remember(controller) { controller?.systemBarsBehavior }
    var navigationVisibilityToRestore by remember(controller) { mutableStateOf<Boolean?>(null) }
    DisposableEffect(window, controller) {
        onDispose {
            controller?.let {
                it.systemBarsBehavior = originalBehavior
                    ?: WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                it.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    fun hideNavigationBar() {
        controller?.let {
            if (navigationVisibilityToRestore == null) {
                navigationVisibilityToRestore = window?.decorView
                    ?.let(ViewCompat::getRootWindowInsets)
                    ?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
            }
            it.hide(WindowInsetsCompat.Type.navigationBars())
        }
    }

    fun restoreNavigationBar() {
        controller?.let {
            navigationVisibilityToRestore?.let { visible ->
                if (visible) it.show(WindowInsetsCompat.Type.navigationBars())
                else it.hide(WindowInsetsCompat.Type.navigationBars())
            }
            navigationVisibilityToRestore = null
        }
    }

    fun applyHiddenState(statusBarHidden: Boolean, navBarHidden: Boolean) {
        controller?.let {
            it.systemBarsBehavior = if (statusBarHidden || navBarHidden) {
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                originalBehavior ?: WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
            if (statusBarHidden) {
                if (navBarHidden) hideNavigationBar()
                it.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                it.show(WindowInsetsCompat.Type.statusBars())
                if (navBarHidden) hideNavigationBar() else restoreNavigationBar()
            }
        }
    }

    val windowFocused = WindowFocusState.focused
    val configuration = LocalConfiguration.current
    LaunchedEffect(controller, hidden, navigationBarHidden, windowFocused, configuration) {
        if (windowFocused) applyHiddenState(hidden, navigationBarHidden)
    }

    val lifecycleOwner = activity as? LifecycleOwner
    DisposableEffect(lifecycleOwner, controller, hidden, navigationBarHidden) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (WindowFocusState.focused) applyHiddenState(hidden, navigationBarHidden)
                }
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }
}
