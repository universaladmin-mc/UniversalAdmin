package dev.universaladmin.doctor;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;

/**
 * One line of a {@link DoctorReport}.
 *
 * @param check    the id of the check it comes from
 * @param name     what that check looks at
 * @param ownWords whether UniversalAdmin wrote the arguments itself. What an extension passes may be
 *                 anything and does not go into the report file, see {@link DoctorTexts}
 */
public record DoctorLine(Key check, MessageKey name, HealthResult result, boolean ownWords) {
}
