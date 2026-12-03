package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;

import com.depopilot.server.approval.Requester;
import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.mcp.McpViews.NoPlanResult;
import com.depopilot.server.mcp.McpViews.PlanResult;
import com.depopilot.server.planning.PlanProposal;
import com.depopilot.server.planning.PlanningService;
import com.depopilot.server.planning.ProposePlanCommand;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.security.CurrentUser;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
class PlanningTools {

    static final String PROPOSED_MESSAGE = "Plan önerisi kaydedildi ve müdür onayını bekliyor (PENDING_APPROVAL). "
            + "Siparişlerin ve araçların durumu değişmedi; kullanıcıya planın yapıldığını değil, önerildiğini ve "
            + "web arayüzünden onaylanması gerektiğini söyle.";

    private final McpToolRunner runner;
    private final AccessGuard accessGuard;
    private final PlanningService planning;
    private final Clock clock;

    PlanningTools(McpToolRunner runner, AccessGuard accessGuard, PlanningService planning, Clock clock) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.planning = planning;
        this.clock = clock;
    }

    @McpTool(name = "propose_shipment_plan", title = "Sevkiyat planı öner",
            description = """
                    Verilen şehirler ve teslim tarihi için sevkiyat planı ÖNERİR. Teslim tarihi o güne kadar olan, \
                    henüz planlanmamış (Yeni) ve stoğu yeterli siparişleri alır; aynı müşterinin siparişlerini tek \
                    durakta birleştirir; araç atamasını ve durak sırasını OR-Tools ile hesaplar ve basit yöntemle \
                    karşılaştırır. "Yarın teslim edilecek İzmir siparişlerini planla", "Manisa için bugünün \
                    sevkiyatını hazırla" gibi isteklerde kullan. Rota veya araç yüklemesini asla kendin oluşturma. \
                    Sonuç bir öneridir: plan PROPOSED kaydedilir ve müdür onayına düşer (status = \
                    PENDING_APPROVAL, actionId). Onaylanmadan hiçbir sipariş veya araç durumu değişmez; kullanıcıya \
                    "yapıldı" deme, "onayınızı bekliyor" de. Karşılaştırma için comparison.summary alanını aynen \
                    aktar; ayrıntı için get_plan kullan.""",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false,
                    openWorldHint = false))
    public CallToolResult proposeShipmentPlan(
            @McpToolParam(description = "Planlanacak şehirler, ör. [\"İzmir\", \"Manisa\"]. Geçerli şehirler: "
                    + "İzmir, Manisa, Aydın") List<String> cities,
            @McpToolParam(description = "Teslim tarihi YYYY-AA-GG (ör. 2026-12-03) ya da 'bugün' / 'yarın'")
            String deliveryDate,
            @McpToolParam(required = false, description = """
                    İsteğe bağlı: kullanılacak araçların plakaları (ör. "35 DP 101") ya da kimlikleri. \
                    Verilmezse o gün müsait olan tüm araçlar kullanılır.""")
            List<String> vehicleIds) {
        return runner.run("propose_shipment_plan", AuditArguments.of("cities", cities,
                "deliveryDate", deliveryDate, "vehicleIds", vehicleIds), () -> {
            CurrentUser user = accessGuard.require(MANAGER, DISPATCHER);
            LocalDate date = ToolArguments.requiredDate(deliveryDate, LocalDate.now(clock), "deliveryDate");
            PlanProposal proposal = planning.propose(new ProposePlanCommand(cities, date, vehicleIds),
                    Requester.mcp(user));
            return proposal.created() ? PlanResult.from(proposal.plan(), true, PROPOSED_MESSAGE)
                    : NoPlanResult.from(proposal);
        });
    }

    @McpTool(name = "get_plan", title = "Sevkiyat planı",
            description = """
                    Kayıtlı bir sevkiyat planının özetini döner: durumu (planStatus: önerildi, onaylandı, \
                    reddedildi, süresi doldu; onaylayan), araç başına durak ve sipariş sayısı, \
                    uğranan ilçeler, km ve doluluk oranları; basit yönteme göre araç ve km farkı (hazır \
                    hesaplanmış; comparison.summary alanını aynen aktar); plana alınamayan siparişler ve nedenleri. \
                    propose_shipment_plan sonucundaki planId ile ya da "12 numaralı planı göster" gibi isteklerde \
                    kullan.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult getPlan(
            @McpToolParam(description = "Plan kimliği (propose_shipment_plan sonucundaki planId), ör. 12")
            Long planId) {
        return runner.run("get_plan", AuditArguments.of("planId", planId), () -> {
            accessGuard.require(MANAGER, DISPATCHER);
            if (planId == null) {
                throw new InvalidInputException("'planId' boş olamaz.");
            }
            return PlanResult.from(planning.get(planId), false, null);
        });
    }
}
