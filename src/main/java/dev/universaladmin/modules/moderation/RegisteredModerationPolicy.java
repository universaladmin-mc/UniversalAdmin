package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.Actor;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.moderation.ModerationPolicy;
import dev.universaladmin.moderation.PunishmentType;
import java.util.UUID;

/**
 * The policy an extension registered, looked up for every punishment -
 * extensions start after this module and can be disabled before it. Without
 * one, whoever has the permission may punish anyone.
 */
final class RegisteredModerationPolicy implements ModerationPolicy {

    private final ServiceRegistry services;

    RegisteredModerationPolicy(ServiceRegistry services) {
        this.services = services;
    }

    @Override
    public boolean canPunish(Actor actor, PunishmentType type, UUID targetId) {
        return services.get(ModerationPolicy.class)
                .map(policy -> policy.canPunish(actor, type, targetId))
                .orElse(true);
    }
}
