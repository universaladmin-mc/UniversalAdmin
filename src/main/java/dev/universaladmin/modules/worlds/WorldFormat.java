package dev.universaladmin.modules.worlds;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How the module writes numbers: the same in every message, form and audit entry, whatever language the server runs in. */
public final class WorldFormat {

    private static final int DECIMALS = 3;

    private WorldFormat() {
    }

    /** "12", "12.5", "0.25" - no grouping, never "1.0E7". */
    public static String number(double value) {
        if (!Double.isFinite(value)) {
            return String.valueOf(value);
        }
        return BigDecimal.valueOf(value).setScale(DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
