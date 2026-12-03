package com.depopilot.server.planning;

import com.depopilot.server.customer.Customer;
import com.depopilot.server.fleet.Vehicle;
import com.depopilot.server.fleet.VehicleType;
import com.depopilot.server.optimization.routing.PlanComparison;
import com.depopilot.server.optimization.routing.PlanMetrics;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

public final class PlanViews {

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private PlanViews() {
    }

    public record PlanSummary(Long id, PlanStatus status, String statusLabel, LocalDate deliveryDate,
            List<String> cities, int vehicleCount, double totalKm, int droppedOrderCount, String createdBy,
            LocalDateTime createdAt) {

        static PlanSummary from(ShipmentPlan p) {
            return new PlanSummary(p.getId(), p.getStatus(), p.getStatus().label(), p.getDeliveryDate(),
                    p.getCities(), p.getMetrics().vehicleCount(), p.getMetrics().totalKm(),
                    p.getDroppedOrders().size(), p.getCreatedBy(), p.getCreatedAt());
        }
    }

    /**
     * Plan ayrıntısı. {@code metrics} OR-Tools planı, {@code baselineMetrics} basit yöntemdir; {@code comparison}
     * farkları sunucuda hesaplanmış olarak taşır (model hesap yapmaz). {@code actionId} planın onay talebidir.
     */
    public record PlanDetail(Long id, PlanStatus status, String statusLabel, LocalDate deliveryDate,
            List<String> cities, String createdBy, LocalDateTime createdAt, Long actionId, String approvedBy,
            int orderCount, int stopCount, PlanMetrics metrics, PlanMetrics baselineMetrics, Comparison comparison,
            List<ShipmentView> shipments, List<DroppedOrderView> droppedOrders) {

        static PlanDetail from(ShipmentPlan p, Long actionId) {
            List<ShipmentView> shipments = p.getShipments().stream().map(ShipmentView::from).toList();
            return new PlanDetail(p.getId(), p.getStatus(), p.getStatus().label(), p.getDeliveryDate(),
                    p.getCities(), p.getCreatedBy(), p.getCreatedAt(), actionId, p.getApprovedBy(),
                    shipments.stream().mapToInt(ShipmentView::orderCount).sum(),
                    shipments.stream().mapToInt(ShipmentView::stopCount).sum(), p.getMetrics(),
                    p.getBaselineMetrics(), Comparison.of(p.getBaselineMetrics(), p.getMetrics()), shipments,
                    p.getDroppedOrders().stream().map(DroppedOrderView::from).toList());
        }
    }

    /**
     * @param vehicleCountDiff   OR-Tools − basit (negatif = daha az araç)
     * @param totalKmDiffPercent (OR-Tools − basit) / basit × 100
     * @param summary            Türkçe tek cümle, ör. "Basit plana göre 1 araç daha az ve %23,4 daha az km."
     */
    public record Comparison(int baselineVehicleCount, double baselineTotalKm, int vehicleCountDiff,
            Double totalKmDiffPercent, String summary) {

        static Comparison of(PlanMetrics baseline, PlanMetrics optimized) {
            int vehicleDiff = optimized.vehicleCount() - baseline.vehicleCount();
            Double kmDiff = PlanComparison.totalKmDiffPercent(baseline, optimized);
            return new Comparison(baseline.vehicleCount(), baseline.totalKm(), vehicleDiff, kmDiff,
                    summary(vehicleDiff, kmDiff));
        }

        static String summary(int vehicleDiff, Double kmDiff) {
            String km;
            if (kmDiff == null || kmDiff == 0) {
                km = "aynı km";
            } else {
                km = String.format(TURKISH, "%%%.1f daha %s km", Math.abs(kmDiff), kmDiff < 0 ? "az" : "fazla");
            }
            if (vehicleDiff == 0) {
                return "Basit plana göre aynı sayıda araçla " + km + ".";
            }
            return "Basit plana göre %d araç daha %s ve %s.".formatted(Math.abs(vehicleDiff),
                    vehicleDiff < 0 ? "az" : "fazla", km);
        }
    }

    public record ShipmentView(Long id, VehicleInfo vehicle, ShipmentStatus status, String statusLabel,
            int stopCount, int orderCount, double totalWeightKg, double totalVolumeM3, double weightUtilizationPct,
            double volumeUtilizationPct, double distanceKm, List<StopView> stops) {

        static ShipmentView from(Shipment s) {
            Vehicle v = s.getVehicle();
            List<StopView> stops = s.getStops().stream().map(StopView::from).toList();
            return new ShipmentView(s.getId(), VehicleInfo.from(v), s.getStatus(), s.getStatus().label(),
                    stops.size(), stops.stream().mapToInt(st -> st.orders().size()).sum(), s.getTotalWeightKg(),
                    s.getTotalVolumeM3(), percent(s.getTotalWeightKg(), v.getMaxWeightKg()),
                    percent(s.getTotalVolumeM3(), v.getMaxVolumeM3()), s.getDistanceKm(), stops);
        }
    }

    public record VehicleInfo(Long id, String plate, VehicleType type, String typeLabel, double maxWeightKg,
            double maxVolumeM3) {

        static VehicleInfo from(Vehicle v) {
            return new VehicleInfo(v.getId(), v.getPlate(), v.getType(), v.getType().label(), v.getMaxWeightKg(),
                    v.getMaxVolumeM3());
        }
    }

    public record StopView(int sequence, Long customerId, String customerName, String district, String city,
            double lat, double lon, List<OrderRef> orders) {

        static StopView from(ShipmentStop st) {
            Customer c = st.getCustomer();
            return new StopView(st.getSequence(), c.getId(), c.getName(), c.getDistrict(), c.getCity(), c.getLat(),
                    c.getLon(), st.getOrders().stream().map(o -> new OrderRef(o.getId(), o.getOrderNo())).toList());
        }
    }

    public record OrderRef(Long id, String orderNo) {
    }

    public record DroppedOrderView(Long orderId, String orderNo, DropReason reason, String reasonLabel) {

        static DroppedOrderView from(DroppedOrder d) {
            return new DroppedOrderView(d.orderId(), d.orderNo(), d.reason(), d.reason().label());
        }
    }

    /** Yüzde, bir ondalık. */
    static double percent(double value, double capacity) {
        return Math.round(value / capacity * 1000) / 10.0;
    }
}
