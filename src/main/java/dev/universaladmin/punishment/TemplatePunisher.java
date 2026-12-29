package dev.universaladmin.punishment;

import dev.universaladmin.action.ActionResult;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Punishes with a punishment template on the plugin's own behalf - how
 * another built-in module (the chat protection) hands a player over to the
 * Moderation module without knowing its classes. Provided through the
 * {@link dev.universaladmin.core.ServiceRegistry} while the Moderation module
 * is enabled; everything a punishment by staff has - the template's next
 * step, protected players, the audit entry, the notice to staff, the other
 * servers of a network - applies as usual.
 */
public interface TemplatePunisher {

    /** A template that can be used, with the name staff know it by. */
    record Template(String id, String name) {
    }

    /** Every template, in the order of {@code punishment-templates.yml}. */
    List<Template> templates();

    /**
     * Gives {@code targetId} the next step of {@code template} - unless an
     * {@link dev.universaladmin.action.ActionGuard} protects them, which is
     * asked as if a person without a rank did it. The result is a failure with
     * {@link ActionResult.FailureReason#NOT_PERMITTED} then.
     *
     * @param issuer who the punishment is from, as the audit log and the history show it
     * @param note   added to the template's reason, or {@code null}
     */
    CompletableFuture<? extends ActionResult<?>> punish(String issuer, UUID targetId, String template, String note);
}
