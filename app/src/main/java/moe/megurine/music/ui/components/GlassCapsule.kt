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

package moe.megurine.music.ui.components
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Stable
import top.yukonga.miuix.kmp.material.GlassShape

@Stable
fun GlassCapsule(): GlassShape = GlassShape(
    CornerSize(50),
    CornerSize(50),
    CornerSize(50),
    CornerSize(50),
)
