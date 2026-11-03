package com.worksphere.backend.task;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds the dynamic WHERE clause for task search. organization_id is ALWAYS applied first. */
public final class TaskSpecifications {

    private TaskSpecifications() {
    }

    public static Specification<Task> forOrganization(Long organizationId, TaskFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), organizationId));

            if (filter.projectId() != null) {
                predicates.add(cb.equal(root.get("projectId"), filter.projectId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.priority() != null) {
                predicates.add(cb.equal(root.get("priority"), filter.priority()));
            }
            if (filter.assigneeId() != null) {
                predicates.add(cb.equal(root.get("assigneeId"), filter.assigneeId()));
            }
            if (filter.dueBefore() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("dueDate"), filter.dueBefore()));
            }
            if (filter.q() != null && !filter.q().isBlank()) {
                String needle = "%" + escapeLike(filter.q().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), needle, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("description"), "")), needle, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    static String escapeLike(String raw) {
        return raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
