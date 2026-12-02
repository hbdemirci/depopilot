package com.depopilot.server.support;

import com.depopilot.server.security.JwtClaims;
import com.depopilot.server.security.Role;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

public class WithJwtUserSecurityContextFactory implements WithSecurityContextFactory<WithJwtUser> {

    @Override
    public SecurityContext createSecurityContext(WithJwtUser user) {
        Instant now = Instant.now();
        Jwt.Builder jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .issuer("depopilot")
                .subject(user.username())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .claim(JwtClaims.ROLE, user.value().name());
        if (user.value() == Role.CUSTOMER) {
            jwt.claim(JwtClaims.CUSTOMER_ID, user.customerId());
        }
        var authentication = new JwtAuthenticationToken(jwt.build(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.value().name())), user.username());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        return context;
    }
}
