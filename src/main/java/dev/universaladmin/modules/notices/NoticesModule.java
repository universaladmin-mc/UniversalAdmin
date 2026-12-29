package dev.universaladmin.modules.notices;

import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.modules.notices.jdbc.JdbcNoticeRepository;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.status.PlayerStatus;
import java.time.Clock;

/**
 * Messages that wait for a player who was not there: warnings and what came
 * of their reports. The modules those come from hand them to
 * {@link PlayerNotices}; see {@link NoticeService} for when they are shown.
 *
 * <p>Without a switch under {@code modules}: {@code notices.wait-for: 0s}
 * keeps anything from being told later, and staff still see who has read a
 * warning.
 */
public final class NoticesModule implements Module {

    public static final ModuleId ID = ModuleId.core("notices");

    private static final long FIRST_CLEAN_UP_TICKS = 20L * 60;
    private static final long CLEAN_UP_TICKS = 20L * 60 * 60 * 24;

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "Notices")
            .description("Tells players what happened while they were offline: warnings and what came of their reports.")
            .icon(new GuiIcon("feather", "Notices"))
            .build();

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new NoticesMigration());
    }

    @Override
    public void onEnable(ModuleContext context) {
        var platform = context.platform();
        context.registerSetting(NoticesSettings.waitFor());
        NoticeService notices = new NoticeService(new JdbcNoticeRepository(platform.storage().dataSource(), platform.scheduler()),
                platform.settings(), platform.messages(), platform.scheduler(),
                player -> platform.services().get(PlayerStatus.class).map(status -> status.frozen(player)).orElse(false),
                Clock.systemUTC(), context.logger());
        context.registerService(PlayerNotices.class, notices);
        context.resources().closeable(notices::stop);
        context.registerListener(new NoticeListener(notices));
        context.resources().task(platform.plugin().getServer().getScheduler().runTaskTimer(
                platform.plugin(), notices::cleanUp, FIRST_CLEAN_UP_TICKS, CLEAN_UP_TICKS));
    }
}
