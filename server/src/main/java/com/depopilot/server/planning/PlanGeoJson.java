package com.depopilot.server.planning;

import com.depopilot.server.optimization.geo.GeoPoint;
import com.depopilot.server.planning.PlanViews.OrderRef;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanViews.ShipmentView;
import com.depopilot.server.planning.PlanViews.StopView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plan haritası için GeoJSON (RFC 7946, koordinatlar {@code [boylam, enlem]}): depo noktası, her sefer için depodan
 * çıkıp duraklar sırasıyla dolaşan ve depoya dönen bir çizgi, numaralı duraklar. Çizgiler kuş uçuşudur; mesafeler
 * planlamadaki gibi Haversine × yol katsayısıyla hesaplanmıştır (ADR-005), gerçek yol geometrisi yoktur.
 *
 * <p>{@code properties.kind}: {@code DEPOT}, {@code ROUTE}, {@code STOP}. {@code vehicleIndex} seferin plandaki sırası
 * (0'dan); arayüz renkleri bununla seçer.
 */
public final class PlanGeoJson {

    private PlanGeoJson() {
    }

    public record FeatureCollection(String type, long planId, List<Feature> features) {
    }

    public record Feature(String type, Geometry geometry, Map<String, Object> properties) {
    }

    public record Geometry(String type, Object coordinates) {
    }

    static FeatureCollection of(PlanDetail plan, GeoPoint depot) {
        List<Feature> features = new ArrayList<>();
        features.add(point(depot.lon(), depot.lat(), properties("kind", "DEPOT", "name", "Depo")));
        List<ShipmentView> shipments = plan.shipments();
        for (int index = 0; index < shipments.size(); index++) {
            ShipmentView shipment = shipments.get(index);
            List<double[]> line = new ArrayList<>();
            line.add(new double[] {depot.lon(), depot.lat()});
            shipment.stops().forEach(stop -> line.add(new double[] {stop.lon(), stop.lat()}));
            line.add(new double[] {depot.lon(), depot.lat()});
            features.add(new Feature("Feature", new Geometry("LineString", line), properties(
                    "kind", "ROUTE",
                    "shipmentId", shipment.id(),
                    "vehicleIndex", index,
                    "plate", shipment.vehicle().plate(),
                    "vehicleType", shipment.vehicle().typeLabel(),
                    "stopCount", shipment.stopCount(),
                    "orderCount", shipment.orderCount(),
                    "distanceKm", shipment.distanceKm(),
                    "weightUtilizationPct", shipment.weightUtilizationPct(),
                    "volumeUtilizationPct", shipment.volumeUtilizationPct())));
            for (StopView stop : shipment.stops()) {
                features.add(point(stop.lon(), stop.lat(), properties(
                        "kind", "STOP",
                        "shipmentId", shipment.id(),
                        "vehicleIndex", index,
                        "plate", shipment.vehicle().plate(),
                        "sequence", stop.sequence(),
                        "customerName", stop.customerName(),
                        "district", stop.district(),
                        "city", stop.city(),
                        "orderNos", stop.orders().stream().map(OrderRef::orderNo).toList())));
            }
        }
        return new FeatureCollection("FeatureCollection", plan.id(), features);
    }

    private static Feature point(double lon, double lat, Map<String, Object> properties) {
        return new Feature("Feature", new Geometry("Point", new double[] {lon, lat}), properties);
    }

    /** Sıralı özellik haritası (anahtar, değer, anahtar, değer…). */
    private static Map<String, Object> properties(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
