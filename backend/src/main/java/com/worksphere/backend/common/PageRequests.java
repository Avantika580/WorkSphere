package com.worksphere.backend.common;

import com.worksphere.backend.exception.InvalidPaginationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;
import java.util.TreeSet;

/** Validates untrusted paging/sorting input and builds a Pageable. */
public final class PageRequests {

    public static final int MAX_PAGE_SIZE = 100;

    private PageRequests() {
    }

    public static Pageable of(int page, int size, String sortBy, String direction,
                              Set<String> allowedSortFields) {
        if (page < 0) {
            throw new InvalidPaginationException("Page number cannot be negative");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidPaginationException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (!allowedSortFields.contains(sortBy)) {
            throw new InvalidPaginationException(
                    "Invalid sort field. Allowed fields: " + String.join(", ", new TreeSet<>(allowedSortFields)));
        }
        boolean desc = "desc".equalsIgnoreCase(direction);
        if (!desc && !"asc".equalsIgnoreCase(direction)) {
            throw new InvalidPaginationException("Sort direction must be asc or desc");
        }
        Sort sort = desc ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        // Secondary sort on id keeps pagination stable when the primary key has ties.
        if (!"id".equals(sortBy)) {
            sort = sort.and(Sort.by("id").ascending());
        }
        return PageRequest.of(page, size, sort);
    }
}
