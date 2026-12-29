package dev.universaladmin.modules.worlds.action;

/**
 * What a world was changed from and to - for the audit log and for taking it back.
 *
 * @param what     which part of the world, e.g. a game rule's name; {@code null} where the action says it
 * @param oldValue what it was, in the form the action takes
 */
public record WorldChange(String world, String what, String oldValue, String newValue) {
}
