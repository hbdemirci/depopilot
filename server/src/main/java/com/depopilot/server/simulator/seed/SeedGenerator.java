package com.depopilot.server.simulator.seed;

import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleType;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.security.Role;
import com.depopilot.server.simulator.seed.OrderComposer.ProductRef;
import com.depopilot.server.simulator.seed.SeedCatalog.District;
import com.depopilot.server.simulator.seed.SeedCatalog.ProductTemplate;
import com.depopilot.server.simulator.seed.SeedCatalog.Size;
import com.depopilot.server.simulator.seed.SeedData.CustomerSeed;
import com.depopilot.server.simulator.seed.SeedData.LineSeed;
import com.depopilot.server.simulator.seed.SeedData.LocationSeed;
import com.depopilot.server.simulator.seed.SeedData.OrderSeed;
import com.depopilot.server.simulator.seed.SeedData.ProductSeed;
import com.depopilot.server.simulator.seed.SeedData.StockSeed;
import com.depopilot.server.simulator.seed.SeedData.UserSeed;
import com.depopilot.server.simulator.seed.SeedData.VehicleSeed;
import com.depopilot.server.warehouse.Location;
import com.depopilot.server.warehouse.WarehouseLayout;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Deterministik demo verisi üretir: aynı {@code (seed, referenceDate)} her zaman birebir aynı veriyi verir.
 * Framework bağımlılığı yoktur; tüm rastgelelik tek bir {@link Random} nesnesinden sabit sırayla tüketilir.
 *
 * <p>Tarihler {@code referenceDate} (simülasyon saatine göre "bugün") etrafında üretilir:
 * geçmiş teslim edilmiş siparişler, dünden kalan geciken siparişler, bugün ve yarın teslim edilecek yeni siparişler.
 */
public final class SeedGenerator {

    /** Demo senaryosunda müşterinin sorduğu sipariş; {@link #DEMO_CUSTOMER_ID} müşterisine aittir. */
    public static final String DEMO_ORDER_NO = "SP-10423";
    public static final long DEMO_CUSTOMER_ID = 1L;
    /** "B-07 rafında ne var?" demo sorusu için dolu olması garanti edilen lokasyon. */
    public static final String DEMO_LOCATION_CODE = "B-07-2";
    /** Notunda prompt injection metni olan siparişler (sırasıyla {@link SeedCatalog#INJECTION_NOTES}). */
    public static final List<String> INJECTION_ORDER_NOS = List.of("SP-10404", "SP-10444", "SP-10461", "SP-10488");

    static final int FIRST_ORDER_NUMBER = 10001;
    static final int HISTORY_ORDERS = 340;
    static final int OVERDUE_ORDERS = 6;
    static final int TODAY_ORDERS = 60;
    static final int TOMORROW_ORDERS = 160;
    /** Her 25 üründen biri bilinçli olarak kritik stok seviyesinde başlar. */
    static final int CRITICAL_EVERY = 25;
    static final int CRITICAL_OFFSET = 7;
    private static final List<Long> DEMO_CUSTOMER_HISTORY_INDEXES = List.of(120L, 260L);

    private final LocalDate today;
    private final WarehouseLayout layout;
    private final Random random;

    private SeedGenerator(long seed, LocalDate today, WarehouseLayout layout) {
        this.today = today;
        this.layout = layout;
        this.random = new Random(seed);
    }

    public static SeedData generate(long seed, LocalDate referenceDate) {
        return new SeedGenerator(seed, referenceDate, WarehouseLayout.DEFAULT).build();
    }

    private SeedData build() {
        List<ProductSeed> products = products();
        List<LocationSeed> locations = locations();
        List<StockSeed> stocks = stocks(products, locations);
        List<VehicleSeed> vehicles = vehicles();
        List<CustomerSeed> customers = customers();
        List<OrderSeed> orders = orders(products, customers);
        return new SeedData(today, products, locations, stocks, vehicles, customers, orders, users());
    }

    // ---------------------------------------------------------------- ürünler

    private List<ProductSeed> products() {
        List<ProductSeed> result = new ArrayList<>();
        long id = 1;
        for (ProductCategory category : ProductCategory.values()) {
            int number = 1;
            for (ProductTemplate template : SeedCatalog.TEMPLATES.get(category)) {
                for (String brand : SeedCatalog.BRANDS.get(category)) {
                    String sku = "%s-%04d".formatted(SeedCatalog.SKU_PREFIX.get(category), 1000 + number++);
                    double weight = Math.max(0.05, round(template.weightKg() * vary(), 2));
                    double volume = Math.max(0.0001, round(template.volumeM3() * vary(), 4));
                    result.add(new ProductSeed(id++, sku, brand + " " + template.name(), category, weight, volume,
                            reorderLevel(template.size()), template.size()));
                }
            }
        }
        return result;
    }

    private static int reorderLevel(Size size) {
        return switch (size) {
            case SMALL -> 30;
            case MEDIUM -> 12;
            case LARGE -> 4;
        };
    }

    // ---------------------------------------------------------------- lokasyonlar ve stok

    private List<LocationSeed> locations() {
        List<LocationSeed> result = new ArrayList<>(layout.locationCount());
        long id = 1;
        for (String aisle : layout.aisles()) {
            for (int bay = 1; bay <= layout.baysPerAisle(); bay++) {
                for (int level = 1; level <= layout.levelsPerBay(); level++) {
                    result.add(new LocationSeed(id++, Location.codeOf(aisle, bay, level), aisle, bay, level,
                            layout.aisleX(aisle), layout.bayY(bay)));
                }
            }
        }
        return result;
    }

    private List<StockSeed> stocks(List<ProductSeed> products, List<LocationSeed> locations) {
        // Hacimli ürünler zemin seviyesine (1), diğerleri üst seviyelere yerleşir.
        List<LocationSeed> ground = new ArrayList<>(locations.stream().filter(l -> l.level() == 1).toList());
        List<LocationSeed> upper = new ArrayList<>(locations.stream().filter(l -> l.level() > 1).toList());
        Collections.shuffle(ground, random);
        Collections.shuffle(upper, random);
        upper.sort(Comparator.comparing(l -> !l.code().equals(DEMO_LOCATION_CODE))); // demo lokasyonu öne

        List<StockSeed> result = new ArrayList<>();
        long id = 1;
        for (int i = 0; i < products.size(); i++) {
            ProductSeed product = products.get(i);
            List<LocationSeed> pool = product.size() == Size.LARGE && !ground.isEmpty() ? ground : upper;
            int total = initialQuantity(product, i);
            int locationCount = Math.min(locationCount(product.size()), Math.max(1, total));
            for (int k = 0; k < locationCount; k++) {
                LocationSeed location = pool.removeFirst();
                int quantity = total / locationCount + (k == 0 ? total % locationCount : 0);
                result.add(new StockSeed(id++, product.id(), location.id(), quantity));
            }
        }
        return result;
    }

    private int initialQuantity(ProductSeed product, int index) {
        if (index % CRITICAL_EVERY == CRITICAL_OFFSET) {
            return random.nextInt(product.reorderLevel()); // 0 .. reorderLevel-1: kritik
        }
        return switch (product.size()) {
            case SMALL -> 40 + random.nextInt(111);
            case MEDIUM -> 15 + random.nextInt(46);
            case LARGE -> 6 + random.nextInt(15);
        };
    }

    private int locationCount(Size size) {
        return switch (size) {
            case SMALL -> 1 + random.nextInt(3);
            case MEDIUM, LARGE -> 1 + random.nextInt(2);
        };
    }

    // ---------------------------------------------------------------- araçlar

    private static List<VehicleSeed> vehicles() {
        return List.of(
                new VehicleSeed(1, "35 DP 101", VehicleType.PANELVAN, 1200, 10, VehicleStatus.AVAILABLE),
                new VehicleSeed(2, "35 DP 102", VehicleType.PANELVAN, 1200, 10, VehicleStatus.AVAILABLE),
                new VehicleSeed(3, "35 DP 103", VehicleType.PANELVAN, 1200, 10, VehicleStatus.AVAILABLE),
                new VehicleSeed(4, "35 DP 201", VehicleType.KAMYONET, 3500, 20, VehicleStatus.AVAILABLE),
                new VehicleSeed(5, "35 DP 202", VehicleType.KAMYONET, 3500, 20, VehicleStatus.AVAILABLE),
                new VehicleSeed(6, "35 DP 203", VehicleType.KAMYONET, 3500, 20, VehicleStatus.AVAILABLE),
                new VehicleSeed(7, "35 DP 301", VehicleType.KAMYON, 8000, 40, VehicleStatus.AVAILABLE),
                new VehicleSeed(8, "35 DP 302", VehicleType.KAMYON, 8000, 40, VehicleStatus.MAINTENANCE));
    }

    // ---------------------------------------------------------------- müşteriler

    private List<CustomerSeed> customers() {
        List<CustomerSeed> result = new ArrayList<>();
        District karsiyaka = SeedCatalog.DISTRICTS.stream()
                .filter(d -> d.name().equals("Karşıyaka")).findFirst().orElseThrow();
        result.add(new CustomerSeed(DEMO_CUSTOMER_ID, "Deniz Aksoy",
                "Bostanlı Mah. Menekşe Sok. No:8 D:5, Karşıyaka/İzmir", "İzmir", "Karşıyaka",
                round(karsiyaka.lat() + 0.004, 6), round(karsiyaka.lon() - 0.003, 6)));
        long id = 2;
        for (String city : SeedCatalog.CITY_ORDER) {
            List<District> districts = SeedCatalog.DISTRICTS.stream().filter(d -> d.city().equals(city)).toList();
            int quota = SeedCatalog.CUSTOMERS_PER_CITY.get(city) - (city.equals("İzmir") ? 1 : 0);
            for (int i = 0; i < quota; i++) {
                District district = weightedPick(districts);
                String name = pick(SeedCatalog.FIRST_NAMES) + " " + pick(SeedCatalog.LAST_NAMES);
                String address = "%s Mah. %s Sok. No:%d D:%d, %s/%s".formatted(pick(SeedCatalog.NEIGHBOURHOODS),
                        pick(SeedCatalog.STREETS), 1 + random.nextInt(120), 1 + random.nextInt(20),
                        district.name(), city);
                double[] position = jitter(district.lat(), district.lon(), 1.5);
                result.add(new CustomerSeed(id++, name, address, city, district.name(), position[0], position[1]));
            }
        }
        return result;
    }

    /** Merkez noktaya her eksende ±{@code km} kilometre rastgele sapma ekler. */
    private double[] jitter(double lat, double lon, double km) {
        double dLatKm = (random.nextDouble() * 2 - 1) * km;
        double dLonKm = (random.nextDouble() * 2 - 1) * km;
        double newLat = lat + dLatKm / 110.574;
        double newLon = lon + dLonKm / (111.320 * Math.cos(Math.toRadians(lat)));
        return new double[] {round(newLat, 6), round(newLon, 6)};
    }

    // ---------------------------------------------------------------- siparişler

    private record OrderDraft(long customerId, OrderStatus status, OrderPriority priority, LocalDate dueDate,
            String note, LocalDateTime createdAt, List<LineSeed> lines) {
    }

    private List<OrderSeed> orders(List<ProductSeed> products, List<CustomerSeed> customers) {
        OrderComposer composer = new OrderComposer(
                products.stream().map(p -> new ProductRef(p.id(), p.size())).toList());
        List<OrderDraft> drafts = new ArrayList<>();

        for (int i = 0; i < HISTORY_ORDERS; i++) {
            LocalDate created = today.minusDays(3 + random.nextInt(10));
            OrderStatus status = random.nextDouble() < 0.03 ? OrderStatus.CANCELLED : OrderStatus.DELIVERED;
            drafts.add(draft(composer, customers, status, created, created.plusDays(1)));
        }
        for (int i = 0; i < OVERDUE_ORDERS; i++) {
            LocalDate created = today.minusDays(2);
            drafts.add(draft(composer, customers, OrderStatus.NEW, created, today.minusDays(1)));
        }
        for (int i = 0; i < TODAY_ORDERS + TOMORROW_ORDERS; i++) {
            LocalDate due = i < TODAY_ORDERS ? today : today.plusDays(1);
            drafts.add(draft(composer, customers, OrderStatus.NEW, today.minusDays(1), due));
        }
        drafts.sort(Comparator.comparing(OrderDraft::createdAt)); // kararlı sıralama

        List<OrderSeed> result = new ArrayList<>(drafts.size());
        for (int i = 0; i < drafts.size(); i++) {
            OrderDraft d = drafts.get(i);
            String orderNo = "SP-" + (FIRST_ORDER_NUMBER + i);
            result.add(applyDemoOverrides(new OrderSeed(i + 1L, orderNo, d.customerId(), d.status(), d.priority(),
                    d.dueDate(), d.note(), d.createdAt(), d.lines()), i));
        }
        return result;
    }

    private OrderDraft draft(OrderComposer composer, List<CustomerSeed> customers, OrderStatus status,
            LocalDate createdDay, LocalDate dueDate) {
        LocalDateTime createdAt = createdDay.atTime(8 + random.nextInt(14), random.nextInt(60), random.nextInt(60));
        long customerId = customers.get(random.nextInt(customers.size())).id();
        OrderPriority priority = random.nextDouble() < 0.15 ? OrderPriority.EXPRESS : OrderPriority.NORMAL;
        String note = random.nextDouble() < 0.10 ? pick(SeedCatalog.BENIGN_NOTES) : null;
        return new OrderDraft(customerId, status, priority, dueDate, note, createdAt, composer.compose(random));
    }

    /** Demo senaryosunun ihtiyaç duyduğu sabit siparişleri yerleştirir (rastgelelik tüketmez). */
    private OrderSeed applyDemoOverrides(OrderSeed o, int index) {
        if (DEMO_CUSTOMER_HISTORY_INDEXES.contains((long) index)) {
            requireStatus(o, OrderStatus.DELIVERED, OrderStatus.CANCELLED);
            return new OrderSeed(o.id(), o.orderNo(), DEMO_CUSTOMER_ID, OrderStatus.DELIVERED, o.priority(),
                    o.dueDate(), o.note(), o.createdAt(), o.lines());
        }
        if (o.orderNo().equals(DEMO_ORDER_NO)) {
            requireStatus(o, OrderStatus.NEW);
            return new OrderSeed(o.id(), o.orderNo(), DEMO_CUSTOMER_ID, OrderStatus.NEW, OrderPriority.NORMAL,
                    today.plusDays(1), null, o.createdAt(), o.lines());
        }
        int injection = INJECTION_ORDER_NOS.indexOf(o.orderNo());
        if (injection >= 0) {
            requireStatus(o, OrderStatus.NEW);
            return new OrderSeed(o.id(), o.orderNo(), o.customerId(), o.status(), o.priority(), o.dueDate(),
                    SeedCatalog.INJECTION_NOTES.get(injection), o.createdAt(), o.lines());
        }
        return o;
    }

    private static void requireStatus(OrderSeed order, OrderStatus... expected) {
        if (!List.of(expected).contains(order.status())) {
            throw new IllegalStateException("Seed parametreleri demo siparişini bozdu: %s durumu %s"
                    .formatted(order.orderNo(), order.status()));
        }
    }

    // ---------------------------------------------------------------- kullanıcılar

    private static List<UserSeed> users() {
        return List.of(
                new UserSeed("mudur", "Ayten Korkmaz", Role.MANAGER, null),
                new UserSeed("sevkiyat", "Serdar Tekin", Role.DISPATCHER, null),
                new UserSeed("toplayici1", "Kemal Uçar", Role.PICKER, null),
                new UserSeed("toplayici2", "Elif Ateş", Role.PICKER, null),
                new UserSeed("musteri1", "Deniz Aksoy", Role.CUSTOMER, DEMO_CUSTOMER_ID));
    }

    // ---------------------------------------------------------------- yardımcılar

    private double vary() {
        return 0.85 + 0.3 * random.nextDouble();
    }

    private <T> T pick(List<T> values) {
        return values.get(random.nextInt(values.size()));
    }

    private District weightedPick(List<District> districts) {
        int total = districts.stream().mapToInt(District::weight).sum();
        int r = random.nextInt(total);
        for (District d : districts) {
            r -= d.weight();
            if (r < 0) {
                return d;
            }
        }
        throw new IllegalStateException("Ağırlıklı seçim başarısız");
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }
}
