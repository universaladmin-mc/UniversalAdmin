package dev.universaladmin.notification;

import dev.universaladmin.core.id.Key;
import java.util.UUID;

/**
 * What each member of the staff switched off - from memory. Looked up through
 * the {@link dev.universaladmin.core.ServiceRegistry}; without it everybody
 * gets everything.
 */
public interface AlertChoices {

    boolean switchedOff(UUID playerId, Key kind);
}
