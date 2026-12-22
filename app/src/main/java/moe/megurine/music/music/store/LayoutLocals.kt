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

package moe.megurine.music.music.store

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop

val LocalFixedWallpaperBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

val LocalIsWideScreen = staticCompositionLocalOf { false }

val LocalRailContentInset = staticCompositionLocalOf<() -> Dp> { { 0.dp } }

val LocalRailObstructionStart = staticCompositionLocalOf<() -> Dp?> { { null } }
