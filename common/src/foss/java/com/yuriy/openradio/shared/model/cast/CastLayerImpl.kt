package com.yuriy.openradio.shared.model.cast

import android.content.Context
import android.view.Menu
import androidx.media3.common.Player

/**
 * The foss edition: no Google Cast and no Google Play services.
 */
@Suppress("UNUSED_PARAMETER")
class CastLayerImpl(context: Context) : CastLayer {

    override fun init() = Unit

    override fun createPlayer(onSession: (Boolean) -> Unit): Player? = null

    override fun setUpRouteButton(context: Context, menu: Menu, itemId: Int) {
        menu.findItem(itemId)?.isVisible = false
    }
}
