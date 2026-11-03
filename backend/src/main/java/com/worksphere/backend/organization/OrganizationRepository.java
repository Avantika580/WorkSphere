package com.worksphere.backend.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrganizationRepository extends JpaRepository<Organization, Long> {

    @Query("""
            select new com.worksphere.backend.organization.OrganizationResponse(
                o.id, o.name, m.role, o.createdAt)
            from Organization o join Membership m on m.organizationId = o.id
            where m.userId = :userId
            order by o.name
            """)
    List<OrganizationResponse> findAllForUser(@Param("userId") Long userId);
}
