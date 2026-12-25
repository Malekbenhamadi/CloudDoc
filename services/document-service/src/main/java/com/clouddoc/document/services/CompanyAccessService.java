package com.clouddoc.document.services;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class CompanyAccessService {

    private static final Set<String> COMPANY_ROLES = Set.of("COMPANY_ADMIN", "EMPLOYEE", "REVIEWER");
    private static final Set<String> DOCUMENT_CREATION_ROLES = Set.of("COMPANY_ADMIN", "EMPLOYEE");
    private static final Set<String> DOCUMENT_DELETION_ROLES = Set.of("COMPANY_ADMIN");

    public void requireCompanyMember(Jwt jwt, UUID companyId) {
        requireRole(jwt, companyId, COMPANY_ROLES);
    }

    public void requireDocumentCreationPermission(Jwt jwt, UUID companyId) {
        requireRole(jwt, companyId, DOCUMENT_CREATION_ROLES);
    }

    public void requireDocumentDeletionPermission(Jwt jwt, UUID companyId) {
        requireRole(jwt, companyId, DOCUMENT_DELETION_ROLES);
    }

    private void requireRole(Jwt jwt, UUID companyId, Set<String> allowedRoles) {
        Object membershipsClaim = jwt.getClaims().get("memberships");
        if (membershipsClaim instanceof List<?> memberships) {
            for (Object membershipClaim : memberships) {
                if (membershipClaim instanceof Map<?, ?> membership
                        && companyId.toString().equals(membership.get("companyId"))
                        && membership.get("role") instanceof String role
                        && allowedRoles.contains(role)) {
                    return;
                }
            }
        }

        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No permission for this company");
    }
}
