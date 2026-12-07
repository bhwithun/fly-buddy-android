package com.brian.flybuddy.util

import android.content.Intent
import android.net.Uri
import androidx.navigation.NavController

/**
 * Fly Buddy has no product deep links. The template hosts are not registered.
 */
object DeepLinkUtils {

    fun isDeepLink(@Suppress("UNUSED_PARAMETER") intent: Intent?): Boolean = false

    fun routeFromDeepLink(@Suppress("UNUSED_PARAMETER") uri: Uri): String? = null

    fun handleDeepLink(
        @Suppress("UNUSED_PARAMETER") intent: Intent?,
        @Suppress("UNUSED_PARAMETER") navController: NavController,
    ): Boolean = false
}
