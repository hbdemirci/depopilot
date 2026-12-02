package com.depopilot.server.security;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * MCP tool'larının başında çağrılan açık rol kontrolü: {@code accessGuard.require(Role.MANAGER, Role.DISPATCHER)}.
 * Method security proxy'lerine güvenilmez. Kullanıcı, isteğin SecurityContext'indeki doğrulanmış JWT'den okunur;
 * MCP tool'ları istek thread'inde çalıştığı için (servlet ortamında Spring AI {@code immediateExecution}) bağlam
 * doludur — bu, MCP entegrasyon testlerinde rol bazında doğrulanır.
 */
@Component
public class AccessGuard {

    static final String NOT_AUTHENTICATED = "Bu işlem için oturum açmanız gerekiyor.";

    /** Kullanıcının rollerden birine sahip olmasını şart koşar ve kullanıcıyı döner. */
    public CurrentUser require(Role... allowed) {
        if (allowed.length == 0) {
            throw new IllegalArgumentException("En az bir rol belirtilmeli");
        }
        CurrentUser user = currentUser();
        if (!Arrays.asList(allowed).contains(user.role())) {
            throw new AccessDeniedException("Bu işlem için yetkiniz yok. Gereken rol: " + labels(allowed));
        }
        return user;
    }

    /** Giriş yapmış kullanıcı; oturum yoksa {@link AccessDeniedException}. */
    public CurrentUser currentUser() {
        return findCurrentUser().orElseThrow(() -> new AccessDeniedException(NOT_AUTHENTICATED));
    }

    /** Audit gibi kullanıcının olmayabileceği yerler için. Tutarsız token'da da boş döner. */
    public Optional<CurrentUser> findCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            try {
                return Optional.of(JwtClaims.toCurrentUser(token.getToken()));
            } catch (AccessDeniedException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static String labels(Role... roles) {
        return List.of(roles).stream().map(Role::label).collect(Collectors.joining(" veya "));
    }
}
