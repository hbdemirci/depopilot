package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;

import com.depopilot.server.audit.AuditArguments;
import com.depopilot.server.fleet.FleetService;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleView;
import com.depopilot.server.mcp.McpViews.VehicleEntry;
import com.depopilot.server.mcp.McpViews.VehiclesResult;
import com.depopilot.server.security.AccessGuard;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
class FleetTools {

    private final McpToolRunner runner;
    private final AccessGuard accessGuard;
    private final FleetService fleet;

    FleetTools(McpToolRunner runner, AccessGuard accessGuard, FleetService fleet) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.fleet = fleet;
    }

    @McpTool(name = "list_vehicles", title = "Araç filosu",
            description = """
                    Araçları plaka, tip, azami yük (kg), azami hacim (m³) ve durumuyla döner. "Hangi araçlar \
                    müsait?", "kamyonun kapasitesi ne?", "bakımda araç var mı?" sorularında kullan.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
                    openWorldHint = false))
    public CallToolResult listVehicles(
            @McpToolParam(required = false, description = """
                    Araç durumu: AVAILABLE (müsait), ON_ROUTE (yolda), MAINTENANCE (bakımda). Boşsa tüm araçlar.""")
            String status) {
        return runner.run("list_vehicles", AuditArguments.of("status", status), () -> {
            accessGuard.require(MANAGER, DISPATCHER);
            VehicleStatus filter = ToolArguments.optionalEnum(status, VehicleStatus.class, "araç durumu");
            List<VehicleView> all = fleet.list(filter);
            List<VehicleView> shown = all.stream().limit(McpToolRunner.MAX_ITEMS).toList();
            return new VehiclesResult(all.size(), shown.stream().map(VehicleEntry::from).toList(),
                    all.size() > shown.size(), shown.stream().map(v -> Ref.vehicle(v.id(), v.plate())).toList());
        });
    }
}
