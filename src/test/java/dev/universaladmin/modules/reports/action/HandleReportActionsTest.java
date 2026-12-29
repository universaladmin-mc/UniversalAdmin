package dev.universaladmin.modules.reports.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportCommentRepository;
import dev.universaladmin.modules.reports.ReportRepository;
import dev.universaladmin.modules.reports.ReportService;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** What the team writes about a report is not for the one it is about. */
class HandleReportActionsTest {

    private final UUID reported = UUID.randomUUID();
    private final Set<UUID> topStaff = new HashSet<>();
    private final ReportCommentRepository comments = mock(ReportCommentRepository.class);
    private final HandleReportActions.Comment comment;

    HandleReportActionsTest() {
        Report report = Report.open(UUID.randomUUID(), "Steve", reported, "Mia", "abuses her rights", null, null, null, null, null, Instant.now())
                .withId(7);
        ReportRepository repository = mock(ReportRepository.class);
        when(repository.findById(7L)).thenReturn(CompletableFuture.completedFuture(Optional.of(report)));
        when(comments.add(any())).thenAnswer(call -> CompletableFuture.completedFuture(null));
        comment = new HandleReportActions.Comment(new ReportService(repository, Clock.systemUTC(), topStaff::contains), comments);
    }

    @Test
    void whoeverAReportIsAboutCannotCommentOnIt() {
        ActionResult.Failure<Void> refused = assertInstanceOf(ActionResult.Failure.class, write(reported));

        assertEquals(MessageKey.of("reports.action.about-yourself"), refused.messageKey());
        verify(comments, never()).add(any());
    }

    @Test
    void everybodyElseCan() {
        UUID colleague = UUID.randomUUID();
        assertInstanceOf(ActionResult.Success.class, write(colleague));
        verify(comments).add(argThat(written -> written.reportId() == 7 && colleague.equals(written.authorId())));
    }

    /** As for taking and closing a report: somebody has to be able to. */
    @Test
    void andSoCanWhoeverHasNobodyAboveThem() {
        topStaff.add(reported);
        assertInstanceOf(ActionResult.Success.class, write(reported));
    }

    private ActionResult<Void> write(UUID author) {
        return comment.execute(new ActionContext(Actor.player(author, "Mia", node -> true), Source.GUI),
                new HandleReportActions.CommentInput(7, "talked to her")).join();
    }
}
