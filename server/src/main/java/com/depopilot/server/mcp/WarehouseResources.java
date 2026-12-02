package com.depopilot.server.mcp;

import static com.depopilot.server.security.Role.DISPATCHER;
import static com.depopilot.server.security.Role.MANAGER;
import static com.depopilot.server.security.Role.PICKER;

import com.depopilot.server.fleet.FleetService;
import com.depopilot.server.mcp.McpViews.VehicleEntry;
import com.depopilot.server.security.AccessGuard;
import com.depopilot.server.warehouse.WarehouseLayout;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

/** Sık değişmeyen bağlam verisi: depo yerleşimi ve araç filosu (JSON). */
@Component
class WarehouseResources {

    static final String LAYOUT_URI = "depo://layout";
    static final String FLEET_URI = "depo://fleet";

    private final McpToolRunner runner;
    private final AccessGuard accessGuard;
    private final FleetService fleet;

    WarehouseResources(McpToolRunner runner, AccessGuard accessGuard, FleetService fleet) {
        this.runner = runner;
        this.accessGuard = accessGuard;
        this.fleet = fleet;
    }

    @McpResource(uri = LAYOUT_URI, name = "depo_layout", title = "Depo yerleşimi", mimeType = "application/json",
            description = """
                    Depo yerleşimi: koridorlar, koridor başına raf ve raf başına seviye sayısı, ölçüler (metre), \
                    lokasyon kodu biçimi ve paketleme istasyonunun konumu.""")
    public String layout() {
        return runner.resource(LAYOUT_URI, () -> {
            accessGuard.require(MANAGER, DISPATCHER, PICKER);
            WarehouseLayout layout = WarehouseLayout.DEFAULT;
            return new LayoutResource(layout.aisles(), layout.baysPerAisle(), layout.levelsPerBay(),
                    layout.locationCount(), "<koridor>-<raf, iki hane>-<seviye>; ör. B-07-2 = B koridoru, 7. raf, "
                            + "2. seviye. Seviye 1 zemin seviyesidir.",
                    layout.aisleSpacingM(), layout.baySpacingM(), layout.widthM(), layout.backAisleY(),
                    new Point(layout.packingStationX(), layout.packingStationY()),
                    "Koridorlara yalnızca ön (y=0) ve arka (y=" + layout.backAisleY()
                            + ") çapraz koridorlardan girilir. Paketleme istasyonu ön çapraz koridorun ortasındadır.");
        });
    }

    @McpResource(uri = FLEET_URI, name = "depo_fleet", title = "Araç filosu", mimeType = "application/json",
            description = "Araç filosu: plaka, tip, azami yük (kg), azami hacim (m³) ve güncel durum.")
    public String fleet() {
        return runner.resource(FLEET_URI, () -> {
            accessGuard.require(MANAGER, DISPATCHER);
            List<VehicleEntry> vehicles = fleet.list(null).stream().map(VehicleEntry::from).toList();
            return new FleetResource(vehicles.size(),
                    vehicles.stream().mapToDouble(VehicleEntry::maxWeightKg).sum(),
                    vehicles.stream().mapToDouble(VehicleEntry::maxVolumeM3).sum(), vehicles);
        });
    }

    record LayoutResource(List<String> aisles, int baysPerAisle, int levelsPerBay, int locationCount,
            String locationCodeFormat, double aisleSpacingM, double baySpacingM, double widthM, double lengthM,
            Point packingStation, String access) {
    }

    record Point(double x, double y) {
    }

    record FleetResource(int vehicleCount, double totalMaxWeightKg, double totalMaxVolumeM3,
            List<VehicleEntry> vehicles) {
    }
}
