package com.clouddoc.identity.repositories;

import com.clouddoc.identity.entities.Membership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    List<Membership> findAllByUserId(UUID userId);
}
