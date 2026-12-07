/*
 * Copyright 2017-2023 The "Open Radio" Project. Author: Chernyshov Yuriy
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.yuriy.openradio.shared.model.cast

import android.content.Context
import android.view.Menu
import androidx.media3.common.Player

/**
 * Google Cast, without Google types in the API: the implementation is in src/gms (legacy and modern
 * editions) or a stub in src/foss (the foss edition has no Cast).
 */
interface CastLayer {

    /**
     * Starts connecting to Cast early, so the route button and the player find it ready.
     */
    fun init()

    /**
     * A player for a Cast session, or null when Cast is not available.
     * [onSession] is called with true when a session starts and with false when it ends.
     */
    fun createPlayer(onSession: (Boolean) -> Unit): Player?

    /**
     * Turns menu item [itemId] into the Cast route button (hides it where there is no Cast).
     */
    fun setUpRouteButton(context: Context, menu: Menu, itemId: Int)
}
