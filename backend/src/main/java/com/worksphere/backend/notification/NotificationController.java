package com.worksphere.backend.notification;

import com.worksphere.backend.common.CurrentUser;
import com.worksphere.backend.common.PageRequests;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;

/** A user's own notifications. No org id in the path: they are scoped to the caller. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private static final Set<String> SORT_FIELDS = Set.of("id", "createdAt");

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    public Page<NotificationResponse> list(Authentication auth,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequests.of(page, size, "createdAt", "desc", SORT_FIELDS);
        return service.list(CurrentUser.id(auth), pageable).map(NotificationResponse::from);
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(Authentication auth) {
        return Map.of("count", service.unreadCount(CurrentUser.id(auth)));
    }

    @PostMapping("/{id}/read")
    public NotificationResponse markRead(Authentication auth, @PathVariable Long id) {
        return NotificationResponse.from(service.markRead(CurrentUser.id(auth), id));
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead(Authentication auth) {
        service.markAllRead(CurrentUser.id(auth));
    }
}
