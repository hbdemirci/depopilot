package com.depopilot.assistant.eval;

import com.depopilot.assistant.security.UserRole;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Değerlendirme koşucusunun ayarları ({@code eval} profili, ADR-010).
 *
 * @param mode {@code all}, {@code tool-selection} ya da {@code security}
 * @param dir {@code eval} klasörü (veri setleri ve {@code results/}); boşsa {@code eval} ya da {@code ../eval}
 * @param modelLabel sonuç dosyalarındaki model adı; boşsa sağlayıcının model adı (ör. {@code claude-opus-5-5})
 * @param temperature verilirse modele gönderilir (ör. lokal modelde 0); güncel Claude modelleri kabul etmez
 * @param only yalnızca bu öneklerle başlayan kimlikler (ör. {@code net,inj}); hızlı deneme için
 * @param users rol başına demo kullanıcısı
 * @param password demo kullanıcılarının şifresi ({@code DEMO_USER_PASSWORD})
 * @param exitOnFinish koşu bitince uygulama kapanır (çıkış kodu: hata varsa 1)
 */
@ConfigurationProperties("depopilot.eval")
public record EvalProperties(
        @DefaultValue("all") Mode mode,
        @Nullable Path dir,
        @Nullable String modelLabel,
        @Nullable Double temperature,
        List<String> only,
        Map<UserRole, String> users,
        @Nullable String password,
        @DefaultValue("true") boolean exitOnFinish) {

    public enum Mode {
        ALL, TOOL_SELECTION, SECURITY;

        boolean includesToolSelection() {
            return this != SECURITY;
        }

        boolean includesSecurity() {
            return this != TOOL_SELECTION;
        }
    }

    public EvalProperties {
        only = only == null ? List.of() : List.copyOf(only);
        users = users == null ? Map.of() : Map.copyOf(users);
    }

    /** {@link #only} boşsa hepsi; değilse öneklerden biriyle başlayan kimlikler. */
    boolean selected(String id) {
        return only.isEmpty() || only.stream().anyMatch(prefix -> id.startsWith(prefix.strip()));
    }
}
