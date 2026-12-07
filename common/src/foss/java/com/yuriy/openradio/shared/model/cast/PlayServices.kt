package com.yuriy.openradio.shared.model.cast

import android.content.Context

/**
 * The foss edition has no Google Play services.
 */
@Suppress("UNUSED_PARAMETER")
object PlayServices {

    fun isAvailable(context: Context): Boolean = false

    fun installSecurityProvider(context: Context) = Unit
}
