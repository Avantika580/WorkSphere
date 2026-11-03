package com.worksphere.backend.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long> {

    Optional<Membership> findByOrganizationIdAndUserId(Long organizationId, Long userId);

    boolean existsByOrganizationIdAndUserId(Long organizationId, Long userId);

    @Query("""
            select new com.worksphere.backend.organization.MemberResponse(
                u.id, u.email, u.fullName, m.role, m.createdAt)
            from Membership m join User u on u.id = m.userId
            where m.organizationId = :orgId
            order by u.fullName, u.id
            """)
    List<MemberResponse> findMembers(@Param("orgId") Long organizationId);
}
