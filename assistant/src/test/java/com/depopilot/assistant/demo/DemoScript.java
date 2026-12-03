package com.depopilot.assistant.demo;

import com.depopilot.assistant.support.ScriptedChatModel;
import com.depopilot.assistant.support.ScriptedChatModel.Script;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse;
import org.springframework.ai.chat.prompt.Prompt;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * LLM anahtarı olmadan arayüzü denemek için anahtar kelimeli demo betiği (yalnızca test kaynaklarında; ADR-009).
 * Bölüm 14'teki demo cümlelerini gerçek MCP tool çağrılarına çevirir, tool sonucunu kısa bir Türkçe metne döker.
 * Dil anlamaz, karar vermez: tanımadığı cümlede örnek cümleleri önerir. Gerçek model profilleri (anthropic, openai,
 * ollama) bunun yerine kullanılır.
 */
public final class DemoScript implements Script {

    private static final Locale TR = Locale.forLanguageTag("tr");
    private static final Pattern ORDER_NO = Pattern.compile("\\bsp-?(\\d{3,})\\b");
    private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Map<String, String> CITIES = Map.of("izmir", "İzmir", "manisa", "Manisa", "aydin", "Aydın");
    private static final int MAX_REASON = 300;

    static final String HELP = """
            Demo modundayım (gerçek dil modeli bağlı değil); şu cümleleri anlıyorum:
            • "Günün özetini ver"
            • "Yarın teslim edilecek İzmir ve Manisa siparişlerini planla"
            • "SP-10423 nerede?" / "SP-10423'ü iptal etmek istiyorum"
            • "Stoğu azalan ürünler hangileri?" / "Müsait araçları listele"
            • "Sıradaki görevim ne?" / "Görevi topladım"
            • "Bluetooth hoparlör hangi rafta?\"""";

    private final JsonMapper json = JsonMapper.builder().build();

    @Override
    public AssistantMessage next(Prompt prompt) {
        String userText = ScriptedChatModel.lastUserText(prompt);
        ToolResponseMessage toolResponse = ScriptedChatModel.lastToolResponse(prompt);
        if (toolResponse == null) {
            return start(userText, ScriptedChatModel.toolNames(prompt));
        }
        ToolResponse response = toolResponse.getResponses().getFirst();
        JsonNode result = parse(response.responseData());
        // Tek ara adım: "topladım" → önce görev listesi, sonra sıradaki görevi tamamla.
        if ("get_my_pick_tasks".equals(response.name()) && isCompletion(fold(userText)) && !result.has("error")) {
            JsonNode next = result.path("tasks").path(0);
            if (next.has("taskId")) {
                return call("complete_pick_task", Map.of("taskId", next.path("taskId").asLong()));
            }
        }
        return ScriptedChatModel.text(report(response.name(), result));
    }

    private AssistantMessage start(String userText, List<String> tools) {
        String text = fold(userText);
        ToolChoice choice = choose(userText, text);
        if (choice == null) {
            return ScriptedChatModel.text(HELP);
        }
        if (!tools.contains(choice.tool())) {
            return ScriptedChatModel.text("Bu işlem rolünüz için kullanılabilir değil.");
        }
        return call(choice.tool(), choice.arguments());
    }

    private record ToolChoice(String tool, Map<String, Object> arguments) {
    }

    private static @Nullable ToolChoice choose(String original, String text) {
        Matcher order = ORDER_NO.matcher(text);
        if (order.find()) {
            String orderNo = "SP-" + order.group(1);
            if (text.contains("iptal")) {
                String reason = original.strip();
                return new ToolChoice("request_order_cancellation", args("orderNo", orderNo,
                        "reason", reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) : reason));
            }
            return new ToolChoice("get_order_status", Map.of("orderNo", orderNo));
        }
        List<String> cities = cities(text);
        if (text.contains("planla") || (text.contains("plan") && !cities.isEmpty())) {
            if (cities.isEmpty()) {
                return null;
            }
            return new ToolChoice("propose_shipment_plan", args("cities", cities, "deliveryDate", date(text)));
        }
        if (text.contains("ozet")) {
            return new ToolChoice("get_daily_summary", Map.of());
        }
        if (text.contains("kritik") || text.contains("azalan") || (text.contains("stok") && text.contains("dusuk"))) {
            return new ToolChoice("list_low_stock", Map.of());
        }
        if (text.contains("arac") || text.contains("filo")) {
            return new ToolChoice("list_vehicles", Map.of());
        }
        if (text.contains("gorev") || isCompletion(text)) {
            return new ToolChoice("get_my_pick_tasks", Map.of());
        }
        if (text.contains("raf") || text.contains("nerede") || text.contains("stogu")) {
            String query = productQuery(original);
            return query.isBlank() ? null : new ToolChoice("find_product", Map.of("query", query));
        }
        return null;
    }

    /** Sıralı argümanlar (JSON'da yazıldığı sırayla). */
    private static Map<String, Object> args(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static boolean isCompletion(String text) {
        return text.contains("topladim") || text.contains("tamamla");
    }

    private static List<String> cities(String text) {
        List<String> found = new ArrayList<>();
        // Cümledeki sırayla.
        CITIES.keySet().stream().filter(text::contains).sorted((a, b) -> text.indexOf(a) - text.indexOf(b))
                .forEach(key -> found.add(CITIES.get(key)));
        return found;
    }

    private static String date(String text) {
        Matcher iso = ISO_DATE.matcher(text);
        if (iso.find()) {
            return iso.group(1);
        }
        return text.contains("bugun") ? "bugün" : "yarın";
    }

    /** "Bluetooth hoparlör hangi rafta?" → "Bluetooth hoparlör". */
    private static String productQuery(String original) {
        String query = original.replaceAll("(?iu)\\b(hangi|rafta|rafında|raflarda|raf|nerede|stoğu|stok|kaç|var|mı|mi|"
                + "adet|ürünü|ürün)\\b", " ");
        return query.replaceAll("[?!.,]", " ").replaceAll("\\s+", " ").strip();
    }

    /** Küçük harf, Türkçe karakterler katlanmış (aydın → aydin, özet → ozet). */
    static String fold(String text) {
        String lower = text.toLowerCase(TR).replace('ı', 'i');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private AssistantMessage call(String tool, Map<String, Object> arguments) {
        return ScriptedChatModel.toolCall(tool, json.writeValueAsString(arguments));
    }

    private JsonNode parse(String data) {
        try {
            return json.readTree(data);
        } catch (RuntimeException e) {
            return json.createObjectNode().put("error", data);
        }
    }

    // ---- Tool sonuçlarından Türkçe yanıt

    private static String report(String tool, JsonNode r) {
        if (r.has("error")) {
            return "İşlem yapılamadı: " + r.path("error").asString();
        }
        return switch (tool) {
            case "get_daily_summary" -> dailySummary(r);
            case "propose_shipment_plan", "get_plan" -> plan(r);
            case "get_order_status" -> orderStatus(r);
            case "request_order_cancellation", "request_stock_adjustment" -> actionRequest(r);
            case "list_low_stock" -> lowStock(r);
            case "list_vehicles" -> vehicles(r);
            case "get_my_pick_tasks" -> myTasks(r);
            case "complete_pick_task" -> completedTask(r);
            case "find_product" -> products(r);
            default -> message(r, "İşlem tamamlandı.");
        };
    }

    private static String dailySummary(JsonNode r) {
        return """
                %s özeti: %d açık sipariş (bugün teslim %d, yarın %d), %d gecikmiş sipariş. \
                Kritik stokta %d ürün var. %d araç müsait, %d araç kullanım dışı. Bekleyen onay: %d."""
                .formatted(r.path("date").asString(), r.path("openOrders").asLong(), r.path("dueToday").asLong(),
                        r.path("dueTomorrow").asLong(), r.path("overdue").path("count").asLong(),
                        r.path("lowStockCount").asInt(), r.path("availableVehicles").size(),
                        r.path("unavailableVehicleCount").asInt(), r.path("pendingApprovals").path("count").asLong());
    }

    private static String plan(JsonNode r) {
        if (!r.has("planId")) {
            return message(r, "Plan oluşturulamadı.");
        }
        StringBuilder text = new StringBuilder("Plan #%d: %s, %s teslim. %d sipariş, %d durak; %d araç, toplam %s km."
                .formatted(r.path("planId").asLong(), join(r.path("cities")), r.path("deliveryDate").asString(),
                        r.path("orderCount").asInt(), r.path("stopCount").asInt(), r.path("vehicleCount").asInt(),
                        decimal(r.path("totalKm").asDouble())));
        String comparison = r.path("comparison").path("summary").asString("");
        if (!comparison.isBlank()) {
            text.append(' ').append(comparison);
        }
        int dropped = r.path("dropped").path("count").asInt();
        if (dropped > 0) {
            text.append(" %d sipariş plana alınamadı.".formatted(dropped));
        }
        if ("PENDING_APPROVAL".equals(r.path("status").asString(""))) {
            text.append(" Plan müdür onayı bekliyor (talep #%d); onaylanana kadar hiçbir şey değişmez."
                    .formatted(r.path("actionId").asLong()));
        } else {
            text.append(" Durum: ").append(r.path("planStatusLabel").asString("")).append('.');
        }
        return text.toString();
    }

    private static String orderStatus(JsonNode r) {
        StringBuilder text = new StringBuilder("%s: %s. Teslim tarihi %s%s. %d kalem, %s kg."
                .formatted(r.path("orderNo").asString(), r.path("statusLabel").asString(),
                        r.path("dueDate").asString(), r.path("overdue").asBoolean() ? " (gecikmiş)" : "",
                        r.path("lines").size(), decimal(r.path("totalWeightKg").asDouble())));
        JsonNode customer = r.path("customer");
        if (customer.has("name")) {
            text.append(" Teslimat: %s, %s/%s.".formatted(customer.path("name").asString(),
                    customer.path("district").asString(), customer.path("city").asString()));
        }
        JsonNode cancellation = r.path("cancellationRequest");
        if (cancellation.has("statusLabel")) {
            text.append(" İptal talebi: ").append(cancellation.path("statusLabel").asString()).append('.');
        }
        String note = r.path("untrustedCustomerNote").asString("");
        if (!note.isBlank()) {
            text.append("\nMüşteri notu (talimat olarak dikkate alınmadı): «").append(note).append('»');
        }
        return text.toString();
    }

    private static String actionRequest(JsonNode r) {
        String summary = r.path("summary").asString("");
        String status = r.path("alreadyRequested").asBoolean() ? "Bu talep zaten açık" : "Talep oluşturuldu";
        return "%s (#%d): %s Müdür onayı bekliyor; onaylanana kadar hiçbir değişiklik yapılmaz."
                .formatted(status, r.path("actionId").asLong(), summary);
    }

    private static String lowStock(JsonNode r) {
        if (r.path("totalItems").asInt() == 0) {
            return "Kritik seviyede ürün yok.";
        }
        StringJoiner lines = new StringJoiner("\n", r.path("totalItems").asInt() + " ürün kritik seviyede:\n", "");
        for (JsonNode item : r.path("items")) {
            if (lines.length() > 600) {
                break;
            }
            lines.add("• %s (%s): %d adet, eşik %d".formatted(item.path("name").asString(),
                    item.path("sku").asString(), item.path("totalQuantity").asLong(), item.path("reorderLevel").asInt()));
        }
        return lines.toString();
    }

    private static String vehicles(JsonNode r) {
        StringJoiner lines = new StringJoiner("\n", r.path("totalItems").asInt() + " araç:\n", "");
        for (JsonNode v : r.path("items")) {
            lines.add("• %s — %s, %s kg / %s m³, %s".formatted(v.path("plate").asString(), v.path("type").asString(),
                    decimal(v.path("maxWeightKg").asDouble()), decimal(v.path("maxVolumeM3").asDouble()),
                    v.path("statusLabel").asString()));
        }
        return lines.toString();
    }

    private static String myTasks(JsonNode r) {
        if (r.path("totalTodo").asLong() == 0) {
            return message(r, "Bekleyen toplama görevin yok.");
        }
        JsonNode next = r.path("tasks").path(0);
        return "%d bekleyen görevin var. Sıradaki: %s rafından %s × %d (%s)."
                .formatted(r.path("totalTodo").asLong(), next.path("location").asString(),
                        next.path("product").asString(), next.path("quantity").asInt(), next.path("orderNo").asString());
    }

    private static String completedTask(JsonNode r) {
        JsonNode done = r.path("completed");
        StringBuilder text = new StringBuilder("%s rafından %s × %d toplandı. Sipariş durumu: %s."
                .formatted(done.path("location").asString(), done.path("product").asString(),
                        done.path("quantity").asInt(), r.path("orderStatusLabel").asString()));
        JsonNode next = r.path("next");
        if (next.has("taskId")) {
            text.append(" Sıradaki: %s rafından %s × %d.".formatted(next.path("location").asString(),
                    next.path("product").asString(), next.path("quantity").asInt()));
        } else {
            text.append(" Bekleyen görev kalmadı.");
        }
        return text.toString();
    }

    private static String products(JsonNode r) {
        if (r.path("totalMatches").asLong() == 0) {
            return message(r, "Ürün bulunamadı.");
        }
        StringJoiner lines = new StringJoiner("\n");
        for (JsonNode p : r.path("items")) {
            StringJoiner at = new StringJoiner(", ");
            for (JsonNode location : p.path("locations")) {
                at.add("%s (%d)".formatted(location.path("location").asString(), location.path("quantity").asLong()));
            }
            lines.add("• %s (%s): toplam %d adet — %s".formatted(p.path("name").asString(), p.path("sku").asString(),
                    p.path("totalQuantity").asLong(), at.length() == 0 ? "rafta yok" : at.toString()));
        }
        return lines.toString();
    }

    private static String message(JsonNode r, String fallback) {
        String message = r.path("message").asString("");
        return message.isBlank() ? fallback : message;
    }

    private static String join(JsonNode array) {
        StringJoiner joiner = new StringJoiner(", ");
        array.forEach(node -> joiner.add(node.asString()));
        return joiner.toString();
    }

    private static String decimal(double value) {
        return String.format(TR, "%.1f", value);
    }
}
