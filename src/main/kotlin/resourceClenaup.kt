package com.amqhi

import com.amqhi.services.AuthService

fun cleanupObsoleteResources(authService: AuthService) {
    // TODO: log error on delete obsolete tokens failure
    authService.deleteObsoleteTokens().onSuccess {
        // TODO: log error on delete obsolete user devices failure
        authService.deleteObsoleteUserDevices()
    }
}