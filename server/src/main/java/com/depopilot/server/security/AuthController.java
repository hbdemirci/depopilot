package com.depopilot.server.security;

import com.depopilot.server.security.AuthViews.LoginRequest;
import com.depopilot.server.security.AuthViews.LoginResponse;
import com.depopilot.server.security.AuthViews.UserInfo;
import com.nimbusds.jose.jwk.JWKSet;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuthController {

    private final AuthService auth;
    private final AccessGuard accessGuard;
    private final JWKSet publicJwkSet;

    AuthController(AuthService auth, AccessGuard accessGuard, JWKSet publicJwkSet) {
        this.auth = auth;
        this.accessGuard = accessGuard;
        this.publicJwkSet = publicJwkSet;
    }

    /** Kullanıcı adı + şifre → erişim token'ı. Herkese açık. */
    @PostMapping("/api/auth/login")
    ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(auth.login(request.username(), request.password()));
    }

    /** Token sahibinin bilgileri (web arayüzü sayfa yenilemede kullanır). */
    @GetMapping("/api/auth/me")
    UserInfo me() {
        return auth.me(accessGuard.currentUser());
    }

    /** Token doğrulaması için açık anahtar(lar). Herkese açık; özel anahtar parçaları içermez. */
    @GetMapping(SecurityConfig.JWKS_PATH)
    Map<String, Object> jwks() {
        return publicJwkSet.toJSONObject(true);
    }
}
