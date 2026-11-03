package com.worksphere.backend.event;

import com.worksphere.backend.notification.Notification;
import com.worksphere.backend.notification.NotificationRepository;
import com.worksphere.backend.organization.MembershipRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventProcessingServiceTest {

    @Mock private DomainEventRepository events;
    @Mock private NotificationRepository notifications;
    @Mock private MembershipRepository memberships;
    @Mock private ApplicationEventPublisher publisher;
    @InjectMocks private EventProcessingService processor;

    private DomainEvent event(Long actor, Long target) {
        return new DomainEvent(EventPublisher.TASK_ASSIGNED, 10L, actor, target, 5L, "hello");
    }

    @Test
    void createsNotificationAndMarksEventProcessed() {
        DomainEvent e = event(1L, 2L);
        when(events.lockPendingBatch(EventProcessingService.BATCH_SIZE)).thenReturn(List.of(e));
        when(memberships.existsByOrganizationIdAndUserId(10L, 2L)).thenReturn(true);

        assertEquals(1, processor.processBatch());

        verify(notifications).save(argThat((Notification n) -> n.getUserId().equals(2L) && n.getMessage().equals("hello")));
        verify(publisher).publishEvent(new com.worksphere.backend.realtime.UserNotifiedEvent(2L));
        assertEquals(EventStatus.PROCESSED, e.getStatus());
    }

    @Test
    void skipsRecipientWhoLeftTheOrganization() {
        DomainEvent e = event(1L, 2L);
        when(events.lockPendingBatch(anyInt())).thenReturn(List.of(e));
        when(memberships.existsByOrganizationIdAndUserId(10L, 2L)).thenReturn(false);

        processor.processBatch();

        verify(notifications, never()).save(any());
        assertEquals(EventStatus.PROCESSED, e.getStatus());
    }

    @Test
    void neverNotifiesTheActorAboutTheirOwnAction() {
        DomainEvent e = event(1L, 1L);
        when(events.lockPendingBatch(anyInt())).thenReturn(List.of(e));

        processor.processBatch();

        verify(notifications, never()).save(any());
    }

    @Test
    void failedHandlingIsRetriedThenParkedAsFailed() {
        DomainEvent e = event(1L, 2L);
        when(events.lockPendingBatch(anyInt())).thenReturn(List.of(e));
        when(memberships.existsByOrganizationIdAndUserId(10L, 2L)).thenReturn(true);
        when(notifications.save(any())).thenThrow(new IllegalStateException("db down"));

        processor.processBatch();
        assertEquals(EventStatus.PENDING, e.getStatus());
        assertEquals(1, e.getAttempts());
        assertEquals("db down", e.getLastError());

        for (int i = 1; i < EventProcessingService.MAX_ATTEMPTS; i++) {
            processor.processBatch();
        }
        assertEquals(EventStatus.FAILED, e.getStatus());
        assertEquals(EventProcessingService.MAX_ATTEMPTS, e.getAttempts());
    }

    @Test
    void oneBadEventDoesNotBlockTheRestOfTheBatch() {
        DomainEvent bad = event(1L, 2L);
        DomainEvent good = event(1L, 3L);
        when(events.lockPendingBatch(anyInt())).thenReturn(List.of(bad, good));
        when(memberships.existsByOrganizationIdAndUserId(anyLong(), anyLong())).thenReturn(true);
        when(notifications.save(any())).thenThrow(new IllegalStateException("boom")).thenAnswer(inv -> inv.getArgument(0));

        processor.processBatch();

        assertEquals(EventStatus.PENDING, bad.getStatus());
        assertEquals(EventStatus.PROCESSED, good.getStatus());
    }
}
