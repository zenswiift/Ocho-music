// NavControllerUtils.kt

package com.ocho.ochomusic.ui.utils

import androidx.navigation.NavController
import com.ocho.ochomusic.ui.screens.Screens

fun NavController.backToMain() {
    val mainRoutes = Screens.MainScreens.map { it.route }

    while (previousBackStackEntry != null &&
        currentBackStackEntry?.destination?.route !in mainRoutes
    ) {
        popBackStack()
    }
}
