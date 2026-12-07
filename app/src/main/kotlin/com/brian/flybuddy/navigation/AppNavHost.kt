package com.brian.flybuddy.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.brian.flybuddy.ui.screens.TripScreen

@Composable
fun AppNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = NavRoutes.TRIP,
        modifier = modifier,
    ) {
        composable(NavRoutes.TRIP) {
            TripScreen()
        }
    }
}
