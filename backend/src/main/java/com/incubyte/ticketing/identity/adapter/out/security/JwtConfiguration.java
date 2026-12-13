package com.incubyte.ticketing.identity.adapter.out.security;

import com.incubyte.ticketing.identity.application.TokenIssuer;
import com.incubyte.ticketing.identity.domain.User.Role;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods = false)
class JwtConfiguration {
    private static final String ISSUER = "ticketing";
    private static final String AUDIENCE = "ticketing-api";
    private static final Duration LIFETIME = Duration.ofHours(1);

    @Bean
    SecretKey signingKey(@Value("${JWT_SECRET:}") String encoded) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("JWT_SECRET must be Base64 encoded.");
        }
        if (key.length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 random bytes.");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    TokenIssuer tokenIssuer(SecretKey signingKey, Clock clock) {
        var encoder = NimbusJwtEncoder.withSecretKey(signingKey).algorithm(MacAlgorithm.HS256).build();
        return (subject, role) -> {
            var issued = clock.instant().truncatedTo(ChronoUnit.SECONDS);
            var expires = issued.plus(LIFETIME);
            var claims = JwtClaimsSet.builder().issuer(ISSUER).audience(List.of(AUDIENCE))
                    .subject(subject.toString()).claim("role", role.name())
                    .issuedAt(issued).expiresAt(expires).build();
            var header = JwsHeader.with(MacAlgorithm.HS256).build();
            var jwt = encoder.encode(JwtEncoderParameters.from(header, claims));
            return new TokenIssuer.Session(jwt.getTokenValue(), expires, role);
        };
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey signingKey, Clock clock) {
        var decoder = NimbusJwtDecoder.withSecretKey(signingKey).macAlgorithm(MacAlgorithm.HS256).build();
        var timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(clock);
        timestamps.setAllowEmptyExpiryClaim(false);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
                new JwtIssuerValidator(ISSUER), new JwtAudienceValidator(AUDIENCE),
                jwt -> validateIdentity(jwt, clock.instant())));
        return decoder;
    }

    private static OAuth2TokenValidatorResult validateIdentity(Jwt jwt, Instant now) {
        var invalid = OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        var issued = jwt.getIssuedAt();
        var expiry = jwt.getExpiresAt();
        if (issued == null || expiry == null || issued.isAfter(now) || !expiry.isAfter(now)
                || Duration.between(issued, expiry).compareTo(LIFETIME) > 0) {
            return invalid;
        }
        if (!(jwt.getClaims().get("role") instanceof String role) || jwt.getSubject() == null) {
            return invalid;
        }
        try {
            Role.valueOf(role);
            if (!UUID.fromString(jwt.getSubject()).toString().equals(jwt.getSubject())) return invalid;
        } catch (IllegalArgumentException e) {
            return invalid;
        }
        return OAuth2TokenValidatorResult.success();
    }
}
