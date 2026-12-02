package com.depopilot.server.security;

import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.security.AuthViews.LoginResponse;
import com.depopilot.server.security.AuthViews.UserInfo;
import com.depopilot.server.security.JwtTokenService.IssuedToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Kullanıcı adı + şifre ile giriş ve token üretimi. */
@Service
public class AuthService {

    static final String BAD_CREDENTIALS = "Kullanıcı adı veya şifre hatalı.";

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;

    /**
     * Var olmayan kullanıcıda da bir BCrypt karşılaştırması yapılır; yanıt süresinden kullanıcının var olup
     * olmadığı anlaşılmasın.
     */
    private final String dummyHash;

    public AuthService(AppUserRepository users, PasswordEncoder passwordEncoder, JwtTokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.dummyHash = passwordEncoder.encode("depopilot-dummy-password");
    }

    /**
     * Bilinmeyen kullanıcı, yanlış şifre ve pasif kullanıcı aynı hatayı verir (kullanıcı adı tahmin edilemesin).
     */
    @Transactional(readOnly = true)
    public LoginResponse login(String username, String password) {
        AppUser user = users.findByUsername(username.trim()).orElse(null);
        boolean matches = passwordEncoder.matches(password, user != null ? user.getPasswordHash() : dummyHash);
        if (user == null || !matches || !user.isActive()) {
            throw new AuthenticationFailedException(BAD_CREDENTIALS);
        }
        CurrentUser current = new CurrentUser(user.getUsername(), user.getRole(), user.getCustomerId());
        IssuedToken token = tokens.issue(current);
        return new LoginResponse(token.value(), "Bearer", token.expiresInSeconds(), token.expiresAt(),
                UserInfo.from(user));
    }

    @Transactional(readOnly = true)
    public UserInfo me(CurrentUser current) {
        return users.findByUsername(current.username())
                .map(UserInfo::from)
                .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı: " + current.username()));
    }
}
