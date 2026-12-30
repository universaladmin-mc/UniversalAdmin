package dev.universaladmin.modules.server.action;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Who may join during maintenance, as somebody wants it. Only the difference
 * between the two lists is a change: a colleague may have added or taken off
 * somebody else in the meantime.
 *
 * @param shown  the names whoever changes it had in front of them
 * @param wanted what they made of it
 */
public record AllowedPlayersInput(Set<String> shown, Set<String> wanted) {

    /**
     * @param typed   the names from a form, with commas in between
     * @param account the account a name that is new on the list stands for, see
     *                {@link SetMaintenanceAllowedPlayersAction#account}
     */
    public static AllowedPlayersInput typed(Set<String> shown, String typed, UnaryOperator<String> account) {
        return new AllowedPlayersInput(shown, Arrays.stream(typed == null ? new String[0] : typed.split(","))
                .map(String::trim).filter(name -> !name.isEmpty())
                .map(name -> shown.stream().anyMatch(name::equalsIgnoreCase) ? name : account.apply(name)).collect(Collectors.toSet()));
    }

    public static AllowedPlayersInput with(Set<String> shown, String name) {
        Set<String> wanted = new HashSet<>(shown);
        wanted.add(name);
        return new AllowedPlayersInput(shown, wanted);
    }

    public static AllowedPlayersInput without(Set<String> shown, String... names) {
        return new AllowedPlayersInput(shown,
                shown.stream().filter(other -> Arrays.stream(names).noneMatch(other::equalsIgnoreCase)).collect(Collectors.toSet()));
    }
}
