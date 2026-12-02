package com.depopilot.server.optimization.benchmark;

import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.optimization.geo.GeoPoint;
import com.depopilot.server.optimization.picking.PickPoint;
import com.depopilot.server.optimization.routing.DeliveryOrder;
import com.depopilot.server.optimization.routing.RoutingProblem;
import com.depopilot.server.optimization.routing.VehicleCapacity;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.simulator.seed.SeedData;
import com.depopilot.server.simulator.seed.SeedData.CustomerSeed;
import com.depopilot.server.simulator.seed.SeedData.LineSeed;
import com.depopilot.server.simulator.seed.SeedData.LocationSeed;
import com.depopilot.server.simulator.seed.SeedData.OrderSeed;
import com.depopilot.server.simulator.seed.SeedData.ProductSeed;
import com.depopilot.server.simulator.seed.SeedGenerator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Benchmark örnekleri: demo seed üreticisinin verdiği dünyadan (müşteri konumları, ürün ağırlık/hacimleri, filo)
 * belirli sayıda sipariş seçilerek veritabanısız problem kurulur. Aynı {@code (seed, n)} aynı örneği verir.
 */
final class BenchmarkInstances {

    /** Spec 7.1: depo, İzmir Kemalpaşa civarı. */
    static final GeoPoint DEPOT = new GeoPoint(38.43, 27.42);
    private static final LocalDate REFERENCE_DATE = LocalDate.of(2026, 12, 2);

    private BenchmarkInstances() {
    }

    static RoutingProblem routing(long seed, int orderCount) {
        SeedData data = SeedGenerator.generate(seed, REFERENCE_DATE);
        Map<Long, ProductSeed> products = index(data.products(), ProductSeed::id);
        Map<Long, CustomerSeed> customers = index(data.customers(), CustomerSeed::id);

        List<OrderSeed> pool = new ArrayList<>(data.orders());
        Collections.shuffle(pool, new Random(seed));
        if (orderCount > pool.size()) {
            throw new IllegalArgumentException("Seed'de yeterli sipariş yok: " + orderCount);
        }
        List<DeliveryOrder> orders = pool.subList(0, orderCount).stream().map(o -> {
            CustomerSeed c = customers.get(o.customerId());
            double weight = 0;
            double volume = 0;
            for (LineSeed line : o.lines()) {
                ProductSeed p = products.get(line.productId());
                weight += p.weightKg() * line.quantity();
                volume += p.volumeM3() * line.quantity();
            }
            return new DeliveryOrder(o.id(), c.id(), new GeoPoint(c.lat(), c.lon()), weight, volume,
                    o.priority() == OrderPriority.EXPRESS, o.createdAt());
        }).toList();

        // Servisle aynı kural: müsait araçlar, küçükten büyüğe
        List<VehicleCapacity> vehicles = data.vehicles().stream()
                .filter(v -> v.status() == VehicleStatus.AVAILABLE)
                .sorted(Comparator.comparingDouble((SeedData.VehicleSeed v) -> v.maxVolumeM3())
                        .thenComparingDouble(SeedData.VehicleSeed::maxWeightKg)
                        .thenComparing(SeedData.VehicleSeed::plate))
                .map(v -> new VehicleCapacity(v.id(), v.maxWeightKg(), v.maxVolumeM3()))
                .toList();
        return new RoutingProblem(DEPOT, orders, vehicles);
    }

    /** Seed'deki lokasyonlardan rastgele (tekrarsız) {@code count} raf; giriş sırası rastgeledir. */
    static List<PickPoint> picks(long seed, int count) {
        List<LocationSeed> locations = new ArrayList<>(SeedGenerator.generate(seed, REFERENCE_DATE).locations());
        Collections.shuffle(locations, new Random(seed * 31 + count));
        List<PickPoint> picks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            LocationSeed l = locations.get(i);
            picks.add(new PickPoint(i + 1, l.aisle().charAt(0) - 'A', l.x(), l.y()));
        }
        return picks;
    }

    private static <T> Map<Long, T> index(List<T> values, Function<T, Long> id) {
        return values.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
