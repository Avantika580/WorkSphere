package com.worksphere.backend.common;

import com.worksphere.backend.exception.InvalidPaginationException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PageRequestsTest {

    private static final Set<String> FIELDS = Set.of("id", "name", "createdAt");

    @Test
    void buildsPageableWithStableTieBreaker() {
        Pageable p = PageRequests.of(2, 25, "name", "desc", FIELDS);

        assertEquals(2, p.getPageNumber());
        assertEquals(25, p.getPageSize());
        assertEquals("name: DESC,id: ASC", p.getSort().toString());
    }

    @Test
    void rejectsNegativePage() {
        assertThrows(InvalidPaginationException.class, () -> PageRequests.of(-1, 10, "id", "asc", FIELDS));
    }

    @Test
    void rejectsOutOfRangeSize() {
        assertThrows(InvalidPaginationException.class, () -> PageRequests.of(0, 0, "id", "asc", FIELDS));
        assertThrows(InvalidPaginationException.class, () -> PageRequests.of(0, 101, "id", "asc", FIELDS));
    }

    @Test
    void rejectsUnknownSortFieldSoClientsCannotSortOnArbitraryColumns() {
        assertThrows(InvalidPaginationException.class, () -> PageRequests.of(0, 10, "passwordHash", "asc", FIELDS));
    }

    @Test
    void rejectsBadDirection() {
        assertThrows(InvalidPaginationException.class, () -> PageRequests.of(0, 10, "id", "sideways", FIELDS));
    }
}
