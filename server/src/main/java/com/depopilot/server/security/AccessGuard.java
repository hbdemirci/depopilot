package com.depopilot.server.security;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * MCP tool'larının ve servislerin başında çağrılan açık rol kontrolü:
 * {@code accessGuard.require(Role.MANAGER, Role.DISPATCHER)}. Method security proxy'lerine güvenilmez.
 *
 * <p>Faz 3: kimlik doğrulama yok; MCP yalnızca {@code local} profilinde açık ve kullanıcı
 * {@link CurrentUser#LOCAL_DEVELOPER}. Faz 5'te kullanıcı SecurityContext'teki JWT'den okunacak.
 */
@Component
public class AccessGuard {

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

    public CurrentUser currentUser() {
        return CurrentUser.LOCAL_DEVELOPER;
    }

    private static String labels(Role... roles) {
        return List.of(roles).stream().map(Role::label).collect(Collectors.joining(" veya "));
    }
}
