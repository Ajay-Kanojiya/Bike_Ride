package com.bikeride.core.designsystem

import androidx.compose.runtime.Composable

/**
 * Sets the status-bar icon colour while the calling screen is shown: white icons over the blue
 * brand header ([darkIcons] = false), dark icons over full-screen maps.
 */
@Composable
expect fun SystemBarIcons(darkIcons: Boolean)
