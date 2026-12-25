package com.clouddoc.identity.dto;

import com.clouddoc.identity.entities.MembershipRole;

import java.util.List;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String email,
        List<CompanyMembershipResponse> memberships
) {
    public record CompanyMembershipResponse(UUID companyId, String companyName, MembershipRole role) {
    }
}
