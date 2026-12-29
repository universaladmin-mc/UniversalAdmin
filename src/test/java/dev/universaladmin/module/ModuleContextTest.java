package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.UniversalAdmin;
import java.util.logging.Filter;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class ModuleContextTest {

    /** Without it every module, extensions included, would tell of a database outage by itself. */
    @Test
    void theLoggerOfAModuleHasTheFilterOfThePlugin() {
        Filter filter = entry -> true;
        Logger logger = Logger.getLogger("ModuleContextTest");
        logger.setFilter(filter);
        UniversalAdmin platform = mock(UniversalAdmin.class);
        when(platform.logger()).thenReturn(logger);

        assertSame(filter, ModuleContext.of(ModuleId.of("example", "tickets"), platform).logger().getFilter());
    }
}
