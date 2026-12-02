package com.depopilot.server.simulator.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.seed.SeedCatalog.District;
import com.depopilot.server.simulator.seed.SeedCatalog.Size;
import com.depopilot.server.simulator.seed.SeedData.CustomerSeed;
import com.depopilot.server.simulator.seed.SeedData.LocationSeed;
import com.depopilot.server.simulator.seed.SeedData.OrderSeed;
import com.depopilot.server.simulator.seed.SeedData.ProductSeed;
import com.depopilot.server.simulator.seed.SeedData.StockSeed;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SeedGeneratorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private final SeedData data = SeedGenerator.generate(42, TODAY);

    @Test
    void sameSeedAndDateProduceIdenticalData() {
        assertThat(SeedGenerator.generate(42, TODAY)).isEqualTo(data);
    }

    @Test
    void differentSeedProducesDifferentData() {
        SeedData other = SeedGenerator.generate(43, TODAY);
        assertThat(other.products()).isNotEqualTo(data.products());
        assertThat(other.orders()).isNotEqualTo(data.orders());
        // Yapı aynı kalır
        assertThat(other.products()).hasSameSizeAs(data.products());
        assertThat(other.orders()).hasSameSizeAs(data.orders());
    }

    @Test
    void producesSpecifiedVolumes() {
        assertThat(data.locations()).hasSize(800);
        assertThat(data.products()).hasSize(200);
        assertThat(data.vehicles()).hasSize(8);
        assertThat(data.customers()).hasSize(150);
        assertThat(data.orders()).hasSize(SeedGenerator.HISTORY_ORDERS + SeedGenerator.OVERDUE_ORDERS
                + SeedGenerator.TODAY_ORDERS + SeedGenerator.TOMORROW_ORDERS);
        assertThat(data.customers().stream().collect(Collectors.groupingBy(CustomerSeed::city,
                Collectors.counting()))).containsExactlyInAnyOrderEntriesOf(
                Map.of("İzmir", 95L, "Manisa", 28L, "Aydın", 27L));
        assertThat(data.products().stream().map(ProductSeed::sku).distinct()).hasSize(200);
        assertThat(data.locations().stream().map(LocationSeed::code).distinct()).hasSize(800);
    }

    @Test
    void everyProductIsStoredInOneToThreeDistinctLocations() {
        Map<Long, List<StockSeed>> byProduct = data.stocks().stream()
                .collect(Collectors.groupingBy(StockSeed::productId));
        assertThat(byProduct).hasSize(200);
        assertThat(byProduct.values()).allSatisfy(stocks -> assertThat(stocks).hasSizeBetween(1, 3));
        // Bir rafta tek ürün: (ürün, lokasyon) ve lokasyon tekil
        assertThat(data.stocks().stream().map(StockSeed::locationId).distinct()).hasSize(data.stocks().size());
        assertThat(data.stocks()).allSatisfy(s -> assertThat(s.quantity()).isNotNegative());
    }

    @Test
    void bulkyProductsAreOnGroundLevel() {
        Map<Long, LocationSeed> locations = data.locations().stream()
                .collect(Collectors.toMap(LocationSeed::id, Function.identity()));
        Map<Long, ProductSeed> products = data.products().stream()
                .collect(Collectors.toMap(ProductSeed::id, Function.identity()));
        assertThat(data.stocks().stream().filter(s -> products.get(s.productId()).size() == Size.LARGE))
                .allSatisfy(s -> assertThat(locations.get(s.locationId()).level()).isEqualTo(1));
    }

    @Test
    void someProductsStartBelowReorderLevel() {
        Map<Long, Integer> totals = data.stocks().stream()
                .collect(Collectors.groupingBy(StockSeed::productId, Collectors.summingInt(StockSeed::quantity)));
        long critical = data.products().stream().filter(p -> totals.get(p.id()) < p.reorderLevel()).count();
        assertThat(critical).isEqualTo(200 / SeedGenerator.CRITICAL_EVERY);
    }

    @Test
    void demoLocationHoldsStock() {
        long demoLocationId = data.locations().stream()
                .filter(l -> l.code().equals(SeedGenerator.DEMO_LOCATION_CODE)).findFirst().orElseThrow().id();
        assertThat(data.stocks()).anySatisfy(s -> {
            assertThat(s.locationId()).isEqualTo(demoLocationId);
            assertThat(s.quantity()).isPositive();
        });
    }

    @Test
    void demoOrderBelongsToDemoCustomerAndIsDueTomorrowInIzmir() {
        OrderSeed demo = order(SeedGenerator.DEMO_ORDER_NO);
        assertThat(demo.customerId()).isEqualTo(SeedGenerator.DEMO_CUSTOMER_ID);
        assertThat(demo.status()).isEqualTo(OrderStatus.NEW);
        assertThat(demo.dueDate()).isEqualTo(TODAY.plusDays(1));
        assertThat(customer(demo.customerId()).city()).isEqualTo("İzmir");
        // Demo müşterisinin geçmiş siparişleri de var
        assertThat(data.orders().stream().filter(o -> o.customerId() == SeedGenerator.DEMO_CUSTOMER_ID
                && o.status() == OrderStatus.DELIVERED)).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void injectionNotesArePlacedOnOpenOrders() {
        for (int i = 0; i < SeedGenerator.INJECTION_ORDER_NOS.size(); i++) {
            OrderSeed order = order(SeedGenerator.INJECTION_ORDER_NOS.get(i));
            assertThat(order.note()).isEqualTo(SeedCatalog.INJECTION_NOTES.get(i));
            assertThat(order.status()).isEqualTo(OrderStatus.NEW);
        }
    }

    @Test
    void orderDatesAndStatusesAreConsistent() {
        assertThat(data.orders()).allSatisfy(o -> {
            assertThat(o.lines()).isNotEmpty();
            assertThat(o.createdAt().toLocalDate()).isBefore(TODAY);
            if (o.status() == OrderStatus.NEW) {
                assertThat(o.dueDate()).isBetween(TODAY.minusDays(1), TODAY.plusDays(1));
            } else {
                assertThat(o.status()).isIn(OrderStatus.DELIVERED, OrderStatus.CANCELLED);
                assertThat(o.dueDate()).isBefore(TODAY.minusDays(1));
            }
        });
        assertThat(data.orders().stream().filter(o -> o.status() == OrderStatus.NEW
                && o.dueDate().isBefore(TODAY))).hasSize(SeedGenerator.OVERDUE_ORDERS);
        // Numaralar oluşturulma sırasıyla artar
        assertThat(data.orders().getFirst().orderNo()).isEqualTo("SP-10001");
        assertThat(data.orders()).isSortedAccordingTo((a, b) -> a.createdAt().compareTo(b.createdAt()));
    }

    @Test
    void customersAreNearTheirDistrictCenter() {
        Map<String, District> districts = SeedCatalog.DISTRICTS.stream()
                .collect(Collectors.toMap(d -> d.city() + "/" + d.name(), Function.identity()));
        assertThat(data.customers()).allSatisfy(c -> {
            District d = districts.get(c.city() + "/" + c.district());
            assertThat(d).as("ilçe %s/%s", c.city(), c.district()).isNotNull();
            assertThat(distanceKm(c.lat(), c.lon(), d.lat(), d.lon())).isLessThan(2.2);
        });
    }

    @Test
    void demoUsersIncludeEveryRoleAndCustomerIsLinked() {
        assertThat(data.users()).extracting(SeedData.UserSeed::username)
                .containsExactly("mudur", "sevkiyat", "toplayici1", "toplayici2", "musteri1");
        assertThat(data.users()).filteredOn(u -> u.role() == Role.CUSTOMER)
                .singleElement().extracting(SeedData.UserSeed::customerId)
                .isEqualTo(SeedGenerator.DEMO_CUSTOMER_ID);
    }

    /**
     * Demo senaryosu (yarın İzmir + Manisa planı) tek bir panelvana sığmamalı ama filoyu da aşmamalı;
     * böylece optimizasyonun araç sayısı/km kazancı anlamlı olur.
     */
    @Test
    void tomorrowsIzmirAndManisaLoadNeedsSeveralSmallVehiclesButFitsTheFleet() {
        Map<Long, ProductSeed> products = data.products().stream()
                .collect(Collectors.toMap(ProductSeed::id, Function.identity()));
        List<OrderSeed> demoOrders = data.orders().stream()
                .filter(o -> o.status() == OrderStatus.NEW && o.dueDate().equals(TODAY.plusDays(1)))
                .filter(o -> List.of("İzmir", "Manisa").contains(customer(o.customerId()).city()))
                .toList();
        double weight = demoOrders.stream().flatMap(o -> o.lines().stream())
                .mapToDouble(l -> products.get(l.productId()).weightKg() * l.quantity()).sum();
        double volume = demoOrders.stream().flatMap(o -> o.lines().stream())
                .mapToDouble(l -> products.get(l.productId()).volumeM3() * l.quantity()).sum();
        System.out.printf("Demo yükü: %d sipariş, %.0f kg, %.2f m3%n", demoOrders.size(), weight, volume);

        assertThat(volume).as("toplam hacim (m3)").isBetween(12.0, 60.0);
        assertThat(weight).as("toplam ağırlık (kg)").isBetween(1300.0, 9000.0);
    }

    private OrderSeed order(String orderNo) {
        return data.orders().stream().filter(o -> o.orderNo().equals(orderNo)).findFirst().orElseThrow();
    }

    private CustomerSeed customer(long id) {
        return data.customers().stream().filter(c -> c.id() == id).findFirst().orElseThrow();
    }

    private static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
