package com.amqhi

import com.amqhi.services.AuthService
import com.amqhi.services.ItemsService
import io.vertx.core.Future

fun cleanupObsoleteResources(authService: AuthService, itemsService: ItemsService) : Future<Void> {
    return Future.all(
        // TODO: log error on delete obsolete tokens failure
        authService.deleteObsoleteTokens()
            .compose {
                // TODO: log error on delete obsolete user devices failure
                authService.deleteObsoleteUserDevices()
            },
        itemsService.deleteObsoleteItems()
    ).mapEmpty()
}
