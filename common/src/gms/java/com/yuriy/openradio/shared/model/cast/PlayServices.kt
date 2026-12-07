package com.yuriy.openradio.shared.model.cast

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.security.ProviderInstaller
import com.yuriy.openradio.shared.utils.AppLogger

/**
 * Google Play services, where the edition has them (legacy and modern; not foss).
 */
object PlayServices {

    fun isAvailable(context: Context): Boolean {
        val result = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        AppLogger.i("Google API:$result")
        return result == ConnectionResult.SUCCESS
    }

    /**
     * Newer TLS on old Android (API 19 and lower) from Play services; throws when they are missing.
     */
    fun installSecurityProvider(context: Context) {
        ProviderInstaller.installIfNeeded(context)
    }
}
