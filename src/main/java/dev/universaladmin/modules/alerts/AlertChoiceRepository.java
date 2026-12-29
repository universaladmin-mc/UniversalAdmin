package dev.universaladmin.modules.alerts;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Storage of what everybody switched off; an alert somebody still gets has no line. */
public interface AlertChoiceRepository {

    CompletableFuture<Map<UUID, Set<String>>> findAll();

    CompletableFuture<Set<String>> findByPlayer(UUID playerId);

    CompletableFuture<Void> switchOff(UUID playerId, String kind);

    CompletableFuture<Void> switchOn(UUID playerId, String kind);
}
