package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.ActionId;

/** Ids of the Inventory backups module's actions. */
public final class BackupActionIds {

    public static final ActionId CREATE = ActionId.core("backups.create");
    public static final ActionId RESTORE = ActionId.core("backups.restore");
    /** A waiting restore reaches its player - run by the server, not by staff. */
    public static final ActionId APPLY_WAITING = ActionId.core("backups.restore-waiting");
    public static final ActionId CANCEL_WAITING = ActionId.core("backups.restore-cancel");
    public static final ActionId TAKE_ITEM = ActionId.core("backups.take-item");
    public static final ActionId TELEPORT = ActionId.core("backups.teleport");

    private BackupActionIds() {
    }
}
