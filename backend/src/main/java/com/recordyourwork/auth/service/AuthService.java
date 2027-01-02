package com.recordyourwork.auth.service;

import com.recordyourwork.auth.dto.AuthResponse;
import com.recordyourwork.auth.dto.ForgotPasswordRequest;
import com.recordyourwork.auth.dto.LoginRequest;
import com.recordyourwork.auth.dto.RegisterRequest;
import com.recordyourwork.auth.dto.ResetPasswordRequest;
import com.recordyourwork.auth.dto.VerifyEmailRequest;
import com.recordyourwork.auth.entity.AuditLog;
import com.recordyourwork.auth.entity.AuthToken;
import com.recordyourwork.auth.entity.RefreshToken;
import com.recordyourwork.auth.repository.AuditLogRepository;
import com.recordyourwork.auth.repository.AuthTokenRepository;
import com.recordyourwork.auth.repository.RefreshTokenRepository;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.common.UnauthorizedException;
import com.recordyourwork.rbac.service.RbacService;
import com.recordyourwork.security.JwtService;
import com.recordyourwork.security.RateLimitService;
import com.recordyourwork.security.UserPrincipal;
import com.recordyourwork.user.dto.UserProfileResponse;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.service.UserService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String TOKEN_TYPE_VERIFY_EMAIL = "VERIFY_EMAIL";
    private static final String TOKEN_TYPE_RESET_PASSWORD = "RESET_PASSWORD";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final UserService userService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuthTokenRepository authTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RateLimitService rateLimitService;
    private final EmailService emailService;
    private final RbacService rbacService;

    private final long refreshExpirationMs;
    private final boolean requireEmailVerification;
    private final boolean requireTermsAcceptance;
    private final boolean exposeDevTokens;

    public AuthService(
            UserRepository userRepository,
            UserService userService,
            RefreshTokenRepository refreshTokenRepository,
            AuthTokenRepository authTokenRepository,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RateLimitService rateLimitService,
            EmailService emailService,
            RbacService rbacService,
            @Value("${app.jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs,
            @Value("${app.auth.require-email-verification:false}") boolean requireEmailVerification,
            @Value("${app.auth.require-terms-acceptance:false}") boolean requireTermsAcceptance,
            @Value("${app.auth.expose-dev-tokens:true}") boolean exposeDevTokens
    ) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.refreshTokenRepository = refreshTokenRepository;
        this.authTokenRepository = authTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rateLimitService = rateLimitService;
        this.emailService = emailService;
        this.rbacService = rbacService;
        this.refreshExpirationMs = refreshExpirationMs;
        this.requireEmailVerification = requireEmailVerification;
        this.requireTermsAcceptance = requireTermsAcceptance;
        this.exposeDevTokens = exposeDevTokens;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (requireTermsAcceptance && !Boolean.TRUE.equals(request.acceptTerms())) {
            throw new BadRequestException("You must accept the terms to register");
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new BadRequestException("Password and confirmation password do not match");
        }
        validatePasswordStrength(request.password());

        String canonicalEmail = canonicalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(canonicalEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(canonicalEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole("FACULTY");
        user.setStatus("ACTIVE");
        user.setEmailVerified(!requireEmailVerification);
        user = userRepository.save(user);

        UserProfileResponse profile = userService.getProfile(user.getUserId());
        String rawVerifyToken = createAuthToken(user.getUserId(), TOKEN_TYPE_VERIFY_EMAIL, 86_400L);
        logAudit(user.getUserId(), "USER_REGISTERED", "USER", String.valueOf(user.getUserId()),
                "Registered user account");

        UserPrincipal principal = toPrincipal(user);
        String accessToken = jwtService.generateAccessToken(principal);
        String rawRefreshToken = issueRefreshToken(user.getUserId(), UUID.randomUUID().toString());

        return new AuthResponse(
                "Bearer",
                accessToken,
                jwtService.getAccessExpirationSeconds(),
                rawRefreshToken,
                profile,
                "Registration successful",
                exposeDevTokens ? rawVerifyToken : null
        );
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse login(LoginRequest request, String clientIp) {
        String canonicalEmail = canonicalizeEmail(request.email());
        String rateKey = (clientIp == null ? "unknown" : clientIp) + ":" + canonicalEmail;
        rateLimitService.checkLimit("login", rateKey);

        User user = userRepository.findByEmailIgnoreCase(canonicalEmail).orElse(null);
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            logAudit(user != null ? user.getUserId() : null, "LOGIN_FAILED", "USER", canonicalEmail,
                    "Invalid credentials");
            throw new UnauthorizedException("Invalid email or password");
        }

        if (!"ACTIVE".equalsIgnoreCase(user.getStatus()) || user.getDeletedAt() != null) {
            logAudit(user.getUserId(), "LOGIN_BLOCKED", "USER", String.valueOf(user.getUserId()),
                    "Inactive account");
            throw new UnauthorizedException("Invalid email or password");
        }

        if (requireEmailVerification && !user.isEmailVerified()) {
            throw new UnauthorizedException("Please verify your email address before signing in");
        }

        rateLimitService.reset("login", rateKey);
        UserPrincipal principal = toPrincipal(user);
        String accessToken = jwtService.generateAccessToken(principal);
        String rawRefreshToken = issueRefreshToken(user.getUserId(), UUID.randomUUID().toString());
        UserProfileResponse profile = userService.getProfile(user.getUserId());

        logAudit(user.getUserId(), "LOGIN_SUCCESS", "USER", String.valueOf(user.getUserId()),
                "Authenticated session issued");

        return new AuthResponse(
                "Bearer",
                accessToken,
                jwtService.getAccessExpirationSeconds(),
                rawRefreshToken,
                profile,
                "Login successful",
                null
        );
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new UnauthorizedException("Refresh token is missing");
        }
        String hash = sha256Hex(rawRefreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        if (existing.isRevoked()) {
            // Replay of an already-rotated token: revoke the entire token family
            refreshTokenRepository.revokeFamily(existing.getFamilyId(), Instant.now());
            logAudit(existing.getUserId(), "REFRESH_TOKEN_REUSE_DETECTED", "REFRESH_TOKEN",
                    existing.getFamilyId(), "Revoked token family due to reuse");
            throw new UnauthorizedException("Session expired or revoked. Please sign in again.");
        }

        if (existing.isExpired()) {
            existing.setRevokedAt(Instant.now());
            refreshTokenRepository.save(existing);
            throw new UnauthorizedException("Refresh token expired. Please sign in again.");
        }

        User user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new UnauthorizedException("Account no longer exists"));
        if (!"ACTIVE".equalsIgnoreCase(user.getStatus()) || user.getDeletedAt() != null) {
            throw new UnauthorizedException("Account is not active");
        }

        existing.setRevokedAt(Instant.now());
        refreshTokenRepository.save(existing);

        String rotatedRefresh = issueRefreshToken(user.getUserId(), existing.getFamilyId());
        String newAccessToken = jwtService.generateAccessToken(toPrincipal(user));
        UserProfileResponse profile = userService.getProfile(user.getUserId());

        return new AuthResponse(
                "Bearer",
                newAccessToken,
                jwtService.getAccessExpirationSeconds(),
                rotatedRefresh,
                profile,
                "Token refreshed",
                null
        );
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String hash = sha256Hex(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
            if (!token.isRevoked()) {
                token.setRevokedAt(Instant.now());
                refreshTokenRepository.save(token);
                logAudit(token.getUserId(), "LOGOUT", "REFRESH_TOKEN",
                        String.valueOf(token.getTokenId()), "Session revoked on logout");
            }
        });
    }

    @Transactional
    public AuthResponse forgotPassword(ForgotPasswordRequest request, String clientIp) {
        String canonicalEmail = canonicalizeEmail(request.email());
        rateLimitService.checkLimit("forgot-password",
                (clientIp == null ? "unknown" : clientIp) + ":" + canonicalEmail);

        String devResetToken = null;
        boolean emailSent = false;
        User user = userRepository.findByEmailIgnoreCase(canonicalEmail).orElse(null);
        if (user != null && "ACTIVE".equalsIgnoreCase(user.getStatus())) {
            String rawToken = createAuthToken(user.getUserId(), TOKEN_TYPE_RESET_PASSWORD, 3_600L);
            logAudit(user.getUserId(), "PASSWORD_RESET_REQUESTED", "USER",
                    String.valueOf(user.getUserId()), "Password reset token created");
            if (emailService.isConfigured()) {
                emailSent = emailService.sendPasswordResetEmail(user.getEmail(), user.getFullName(), rawToken);
                if (!emailSent) {
                    logAudit(user.getUserId(), "PASSWORD_RESET_EMAIL_FAILED", "USER",
                            String.valueOf(user.getUserId()), "Email provider failed to send password reset email");
                }
            }
            if (exposeDevTokens) {
                devResetToken = rawToken;
            }
        }

        String responseMessage;
        if (!exposeDevTokens && !emailService.isConfigured()) {
            responseMessage = "Email delivery is not configured yet on the server. Add BREVO_API_KEY (+ MAIL_FROM_EMAIL) or RESEND_API_KEY in Render Environment Settings.";
        } else if (emailService.isConfigured() && user != null && !emailSent && !exposeDevTokens) {
            responseMessage = "Reset token was created, but email delivery failed. Please verify your mail provider settings and sender address.";
        } else {
            responseMessage = "If an account exists for that email, a password reset link and token have been sent.";
        }

        return new AuthResponse(
                null,
                null,
                0,
                null,
                null,
                responseMessage,
                devResetToken
        );
    }

    @Transactional
    public AuthResponse resetPassword(ResetPasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BadRequestException("Password and confirmation password do not match");
        }
        validatePasswordStrength(request.newPassword());

        String hash = sha256Hex(request.token().trim());
        AuthToken token = authTokenRepository.findByTokenHashAndTokenType(hash, TOKEN_TYPE_RESET_PASSWORD)
                .orElseThrow(() -> new BadRequestException("Invalid or expired password reset token"));

        if (token.getUsedAt() != null || Instant.now().isAfter(token.getExpiresAt())) {
            throw new BadRequestException("Invalid or expired password reset token");
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new BadRequestException("Account not found"));

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        token.setUsedAt(Instant.now());
        authTokenRepository.save(token);

        refreshTokenRepository.revokeAllForUser(user.getUserId(), Instant.now());
        logAudit(user.getUserId(), "PASSWORD_RESET_COMPLETED", "USER",
                String.valueOf(user.getUserId()), "Password reset and active refresh tokens revoked");

        return new AuthResponse(null, null, 0, null, null, "Password reset successful. Please sign in.", null);
    }

    @Transactional
    public AuthResponse verifyEmail(VerifyEmailRequest request) {
        String hash = sha256Hex(request.token().trim());
        AuthToken token = authTokenRepository.findByTokenHashAndTokenType(hash, TOKEN_TYPE_VERIFY_EMAIL)
                .orElseThrow(() -> new BadRequestException("Invalid or expired verification token"));

        if (token.getUsedAt() != null || Instant.now().isAfter(token.getExpiresAt())) {
            throw new BadRequestException("Invalid or expired verification token");
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new BadRequestException("Account not found"));

        user.setEmailVerified(true);
        userRepository.save(user);

        token.setUsedAt(Instant.now());
        authTokenRepository.save(token);
        logAudit(user.getUserId(), "EMAIL_VERIFIED", "USER", String.valueOf(user.getUserId()),
                "Email address verified");

        return new AuthResponse(null, null, 0, null, null, "Email verified successfully.", null);
    }

    public long getRefreshExpirationSeconds() {
        return refreshExpirationMs / 1000L;
    }

    private String issueRefreshToken(Long userId, String familyId) {
        String rawToken = generateOpaqueToken();
        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenHash(sha256Hex(rawToken));
        token.setFamilyId(familyId);
        token.setExpiresAt(Instant.now().plusMillis(refreshExpirationMs));
        refreshTokenRepository.save(token);
        return rawToken;
    }

    private String createAuthToken(Long userId, String type, long ttlSeconds) {
        String rawToken = generateOpaqueToken();
        AuthToken authToken = new AuthToken();
        authToken.setUserId(userId);
        authToken.setTokenType(type);
        authToken.setTokenHash(sha256Hex(rawToken));
        authToken.setExpiresAt(Instant.now().plusSeconds(ttlSeconds));
        authTokenRepository.save(authToken);
        return rawToken;
    }

    private void validatePasswordStrength(String password) {
        boolean hasUpper = password.chars().anyMatch(Character::isUpperCase);
        boolean hasLower = password.chars().anyMatch(Character::isLowerCase);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasUpper || !hasLower || !hasDigit) {
            throw new BadRequestException(
                    "Password must contain at least one uppercase letter, one lowercase letter, and one digit"
            );
        }
    }

    private String canonicalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private UserPrincipal toPrincipal(User user) {
        return new UserPrincipal(
                user.getUserId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getRole(),
                user.getDepartmentId(),
                rbacService.getPermissionNamesForRole(user.getRole()),
                "ACTIVE".equalsIgnoreCase(user.getStatus()) && user.getDeletedAt() == null,
                user.isEmailVerified()
        );
    }

    private void logAudit(Long actorUserId, String eventType, String targetType, String targetId, String details) {
        AuditLog entry = new AuditLog();
        entry.setActorUserId(actorUserId);
        entry.setEventType(eventType);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setDetails(details);
        auditLogRepository.save(entry);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
