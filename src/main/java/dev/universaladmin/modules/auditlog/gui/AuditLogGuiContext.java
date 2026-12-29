package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.TaskScheduler;

/** Everything the audit log's pages need, bundled like the other modules' GUI contexts. */
public record AuditLogGuiContext(
        GuiFramework framework, MessageService messages, TaskScheduler scheduler, AuditService auditService,
        ActionRegistry actions, ModuleRegistry modules, ServiceRegistry services,
        PermissionNode viewPermission, PermissionNode detailsPermission) {
}
