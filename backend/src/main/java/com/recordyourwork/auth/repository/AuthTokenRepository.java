package com.recordyourwork.auth.repository;

import com.recordyourwork.auth.entity.AuthToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {
    Optional<AuthToken> findByTokenHashAndTokenType(String tokenHash, String tokenType);
}
