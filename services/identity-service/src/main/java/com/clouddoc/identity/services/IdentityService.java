package com.clouddoc.identity.services;

import com.clouddoc.identity.dto.AuthResponse;
import com.clouddoc.identity.dto.LoginRequest;
import com.clouddoc.identity.dto.RegisterRequest;
import com.clouddoc.identity.dto.UserProfileResponse;
import com.clouddoc.identity.dto.UserProfileResponse.CompanyMembershipResponse;
import com.clouddoc.identity.entities.Company;
import com.clouddoc.identity.entities.Membership;
import com.clouddoc.identity.entities.MembershipRole;
import com.clouddoc.identity.entities.UserAccount;
import com.clouddoc.identity.exceptions.EmailAlreadyRegisteredException;
import com.clouddoc.identity.exceptions.InvalidCredentialsException;
import com.clouddoc.identity.exceptions.PasswordTooLongException;
import com.clouddoc.identity.repositories.CompanyRepository;
import com.clouddoc.identity.repositories.MembershipRepository;
import com.clouddoc.identity.repositories.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class IdentityService {

    private final UserAccountRepository userAccountRepository;
    private final CompanyRepository companyRepository;
    private final MembershipRepository membershipRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public IdentityService(
            UserAccountRepository userAccountRepository,
            CompanyRepository companyRepository,
            MembershipRepository membershipRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService
    ) {
        this.userAccountRepository = userAccountRepository;
        this.companyRepository = companyRepository;
        this.membershipRepository = membershipRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        validateBcryptPasswordLength(request.password());
        String email = normalizeEmail(request.email());
        if (userAccountRepository.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }

        Instant now = Instant.now();
        UserAccount user = userAccountRepository.save(new UserAccount(
                UUID.randomUUID(),
                email,
                passwordEncoder.encode(request.password()),
                now));
        Company company = companyRepository.save(new Company(
                UUID.randomUUID(),
                request.companyName().trim(),
                now));
        membershipRepository.save(new Membership(
                UUID.randomUUID(),
                company.getId(),
                user.getId(),
                MembershipRole.COMPANY_ADMIN,
                now));

        return createAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        UserAccount user = userAccountRepository.findByEmail(email)
                .orElseThrow(InvalidCredentialsException::new);

        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        return createAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(InvalidCredentialsException::new);
        List<Membership> memberships = membershipRepository.findAllByUserId(userId);
        List<UUID> companyIds = memberships.stream().map(Membership::getCompanyId).toList();
        var companiesById = companyRepository.findAllById(companyIds).stream()
                .collect(java.util.stream.Collectors.toMap(Company::getId, company -> company));

        List<CompanyMembershipResponse> profileMemberships = memberships.stream()
                .map(membership -> new CompanyMembershipResponse(
                        membership.getCompanyId(),
                        companiesById.get(membership.getCompanyId()).getName(),
                        membership.getRole()))
                .sorted(Comparator.comparing(CompanyMembershipResponse::companyName))
                .toList();

        return new UserProfileResponse(user.getId(), user.getEmail(), profileMemberships);
    }

    private AuthResponse createAuthResponse(UserAccount user) {
        List<CompanyMembershipResponse> memberships = getMemberships(user.getId());
        return new AuthResponse(
                user.getId(),
                user.getEmail(),
                jwtTokenService.createToken(user, memberships),
                "Bearer",
                jwtTokenService.expiresInSeconds());
    }

    private List<CompanyMembershipResponse> getMemberships(UUID userId) {
        List<Membership> memberships = membershipRepository.findAllByUserId(userId);
        var companiesById = companyRepository.findAllById(
                        memberships.stream().map(Membership::getCompanyId).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(Company::getId, company -> company));

        return memberships.stream()
                .map(membership -> new CompanyMembershipResponse(
                        membership.getCompanyId(),
                        companiesById.get(membership.getCompanyId()).getName(),
                        membership.getRole()))
                .sorted(Comparator.comparing(CompanyMembershipResponse::companyName))
                .toList();
    }

    private void validateBcryptPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new PasswordTooLongException();
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
