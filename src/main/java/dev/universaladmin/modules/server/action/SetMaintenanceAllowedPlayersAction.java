package dev.universaladmin.modules.server.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.server.MaintenanceScope;
import dev.universaladmin.modules.server.MaintenanceService;
import dev.universaladmin.modules.server.MaintenanceState;
import dev.universaladmin.status.Nicks;
import java.util.concurrent.CompletableFuture;

/** Changes one scope's maintenance allow-list - see {@link MaintenanceService#setAllowedPlayers}. */
public final class SetMaintenanceAllowedPlayersAction implements Action<AllowedPlayersInput, MaintenanceState> {

    private final MaintenanceService maintenanceService;
    private final MaintenanceScope scope;

    public SetMaintenanceAllowedPlayersAction(MaintenanceService maintenanceService, MaintenanceScope scope) {
        this.maintenanceService = maintenanceService;
        this.scope = scope;
    }

    /**
     * The account {@code typed} stands for, as the list has to keep it: staff
     * type the name they see, and that may be a nick - also the one of a
     * player the maintenance has just sent away. Who joins is known by the
     * real name.
     */
    public static String account(String typed) {
        return Arguments.knownPlayer(typed).map(player -> PlayerNames.isNick(player.id(), typed) ? PlayerNames.real(player.id(), typed) : typed)
                .or(() -> UniversalAdminProvider.find().flatMap(platform -> platform.services().get(Nicks.class))
                        .flatMap(nicks -> nicks.keptByName(typed)).map(Nicks.Nick::realName))
                .orElse(typed);
    }

    @Override
    public ActionId id() {
        return scope == MaintenanceScope.NETWORK
                ? ServerActionIds.NETWORK_MAINTENANCE_SET_ALLOWED_PLAYERS : ServerActionIds.MAINTENANCE_SET_ALLOWED_PLAYERS;
    }

    @Override
    public CompletableFuture<ActionResult<MaintenanceState>> execute(ActionContext context, AllowedPlayersInput input) {
        String key = scope == MaintenanceScope.NETWORK
                ? "server.result.network-maintenance-allowed" : "server.result.maintenance-allowed";
        return maintenanceService.setAllowedPlayers(scope, input.shown(), input.wanted(), context.actor())
                .thenApply(state -> ActionResult.success(state, MessageKey.of(key), Integer.toString(state.allowedPlayers().size())));
    }
}
