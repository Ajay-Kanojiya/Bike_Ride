package com.bikeride.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds an incoming ride-invite deep link (bikeride://join/CODE) until the Home screen consumes it. */
object DeepLinkInbox {
    private val _pendingInviteLink = MutableStateFlow<String?>(null)
    val pendingInviteLink: StateFlow<String?> = _pendingInviteLink.asStateFlow()

    fun offer(link: String?) {
        if (link != null && link.startsWith("bikeride://join/")) _pendingInviteLink.value = link
    }

    fun consume() {
        _pendingInviteLink.value = null
    }
}
