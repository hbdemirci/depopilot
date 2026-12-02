package com.depopilot.server.planning;

import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.common.ProductQuantity;
import com.depopilot.server.common.TextSearch;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.customer.CustomerRepository;
import com.depopilot.server.fleet.Vehicle;
import com.depopilot.server.fleet.VehicleRepository;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.optimization.geo.GeoPoint;
import com.depopilot.server.optimization.routing.DeliveryOrder;
import com.depopilot.server.optimization.routing.PlanComparison;
import com.depopilot.server.optimization.routing.RouteStop;
import com.depopilot.server.optimization.routing.RoutingPlan;
import com.depopilot.server.optimization.routing.RoutingProblem;
import com.depopilot.server.optimization.routing.ShipmentPlanner;
import com.depopilot.server.optimization.routing.VehicleCapacity;
import com.depopilot.server.optimization.routing.VehicleRoute;
import com.depopilot.server.order.CustomerOrder;
import com.depopilot.server.order.CustomerOrderRepository;
import com.depopilot.server.order.OrderLine;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.planning.PlanViews.PlanDetail;
import com.depopilot.server.planning.PlanViews.PlanSummary;
import com.depopilot.server.warehouse.StockRepository;
import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sevkiyat planı önerisi ve sorgulama. Akış: (1) okuma transaction'ında aday siparişler, stok ve araçlar
 * toplanıp saf Java problemine çevrilir; (2) planlayıcı transaction dışında çalışır (OR-Tools birkaç saniye
 * sürebilir, bağlantı tutulmaz); (3) yazma transaction'ında plan PROPOSED olarak kaydedilir.
 * Öneri sipariş veya araç durumunu değiştirmez; onay akışı Faz 6'da.
 */
@Service
public class PlanningService {

    /** Henüz toplanmamış, plana bağlanmış siparişler stoğu ayırır. */
    static final Set<OrderStatus> STOCK_RESERVING = EnumSet.of(OrderStatus.PLANNED, OrderStatus.PICKING);

    /** Onaylanmış planlardaki araçlar o teslim günü için rezervedir. */
    static final Set<PlanStatus> VEHICLE_RESERVING = EnumSet.of(PlanStatus.APPROVED);

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private static final Sort LIST_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    /** Stok ayırma ve basit yöntem için sıra: ekspres önce, sonra oluşturulma, sonra sipariş no. */
    private static final Comparator<CustomerOrder> PRIORITY_ORDER = Comparator
            .comparing((CustomerOrder o) -> o.getPriority() != OrderPriority.EXPRESS)
            .thenComparing(CustomerOrder::getCreatedAt)
            .thenComparing(CustomerOrder::getOrderNo);

    private final ShipmentPlanRepository plans;
    private final CustomerOrderRepository orders;
    private final CustomerRepository customers;
    private final VehicleRepository vehicles;
    private final StockRepository stocks;
    private final ShipmentPlanner planner;
    private final OptimizationProperties properties;
    private final Clock clock;
    private final TransactionTemplate readTx;
    private final TransactionTemplate writeTx;

    public PlanningService(ShipmentPlanRepository plans, CustomerOrderRepository orders,
            CustomerRepository customers, VehicleRepository vehicles, StockRepository stocks, ShipmentPlanner planner,
            OptimizationProperties properties, Clock clock, PlatformTransactionManager transactionManager) {
        this.plans = plans;
        this.orders = orders;
        this.customers = customers;
        this.vehicles = vehicles;
        this.stocks = stocks;
        this.planner = planner;
        this.properties = properties;
        this.clock = clock;
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
        this.writeTx = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ öneri

    public PlanProposal propose(ProposePlanCommand command, String requestedBy) {
        Prepared prepared = readTx.execute(status -> prepare(command));
        if (prepared.problem().orders().isEmpty()) {
            return new PlanProposal(null, prepared.cities(), prepared.deliveryDate(), prepared.candidateCount(),
                    prepared.insufficient().size());
        }
        PlanComparison comparison = planner.compare(prepared.problem());
        PlanDetail detail = writeTx.execute(status -> save(prepared, comparison, requestedBy));
        return new PlanProposal(detail, prepared.cities(), prepared.deliveryDate(), prepared.candidateCount(),
                prepared.insufficient().size());
    }

    private record Prepared(List<String> cities, LocalDate deliveryDate, RoutingProblem problem,
            List<DroppedOrder> insufficient, Map<Long, String> orderNos, int candidateCount) {
    }

    private Prepared prepare(ProposePlanCommand command) {
        LocalDate today = LocalDate.now(clock);
        LocalDate date = command.deliveryDate();
        if (date == null) {
            throw new InvalidInputException("Teslim tarihi belirtilmeli.");
        }
        if (date.isBefore(today)) {
            throw new InvalidInputException(
                    "Teslim tarihi geçmişte olamaz: " + date + ". Bugün " + today + ".");
        }
        List<String> cities = resolveCities(command.cities());
        List<Vehicle> fleet = resolveVehicles(command.vehicles(), date);

        List<CustomerOrder> candidates = new ArrayList<>(
                orders.findByStatusAndDueDateLessThanEqualAndCustomerCityIn(OrderStatus.NEW, date, cities));
        candidates.sort(PRIORITY_ORDER);

        Map<Long, Long> free = freeStock(candidates);
        List<CustomerOrder> eligible = new ArrayList<>();
        List<DroppedOrder> insufficient = new ArrayList<>();
        for (CustomerOrder order : candidates) {
            Map<Long, Long> need = order.getLines().stream().collect(Collectors.groupingBy(
                    l -> l.getProduct().getId(), Collectors.summingLong(OrderLine::getQuantity)));
            boolean available = need.entrySet().stream()
                    .allMatch(e -> free.getOrDefault(e.getKey(), 0L) >= e.getValue());
            if (available) {
                need.forEach((productId, quantity) -> free.merge(productId, -quantity, Long::sum));
                eligible.add(order);
            } else {
                insufficient.add(new DroppedOrder(order.getId(), order.getOrderNo(), DropReason.INSUFFICIENT_STOCK));
            }
        }

        RoutingProblem problem = new RoutingProblem(properties.depotLocation(),
                eligible.stream().map(PlanningService::toDelivery).toList(),
                fleet.stream().map(v -> new VehicleCapacity(v.getId(), v.getMaxWeightKg(), v.getMaxVolumeM3()))
                        .toList());
        Map<Long, String> orderNos = eligible.stream()
                .collect(Collectors.toMap(CustomerOrder::getId, CustomerOrder::getOrderNo));
        return new Prepared(cities, date, problem, insufficient, orderNos, candidates.size());
    }

    /**
     * Ürün başına serbest stok: tüm lokasyonlardaki stok − henüz toplanmamış planlı siparişlerin kalemleri.
     * (Faz 6'da toplama görevleriyle birlikte yalnızca kalan görevler düşülecek.)
     */
    private Map<Long, Long> freeStock(List<CustomerOrder> candidates) {
        Set<Long> productIds = candidates.stream().flatMap(o -> o.getLines().stream())
                .map(l -> l.getProduct().getId()).collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return new HashMap<>();
        }
        Map<Long, Long> free = new HashMap<>();
        for (ProductQuantity q : stocks.sumOnHandByProduct(productIds)) {
            free.put(q.productId(), q.quantity());
        }
        for (ProductQuantity q : orders.sumLineQuantitiesByProduct(STOCK_RESERVING, productIds)) {
            free.merge(q.productId(), -q.quantity(), Long::sum);
        }
        return free;
    }

    private static DeliveryOrder toDelivery(CustomerOrder o) {
        Customer c = o.getCustomer();
        return new DeliveryOrder(o.getId(), c.getId(), new GeoPoint(c.getLat(), c.getLon()), o.totalWeightKg(),
                o.totalVolumeM3(), o.getPriority() == OrderPriority.EXPRESS, o.getCreatedAt());
    }

    /** Şehir adlarını veritabanındaki yazımlarına çevirir; "İzmir, Manisa" gibi virgüllü girdiyi de ayırır. */
    private List<String> resolveCities(List<String> requested) {
        List<String> tokens = requested.stream()
                .filter(TextSearch::hasText)
                .flatMap(c -> List.of(c.split(",")).stream())
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (tokens.isEmpty()) {
            throw new InvalidInputException("En az bir şehir belirtilmeli (ör. İzmir).");
        }
        List<String> known = new ArrayList<>(customers.findDistinctCities());
        known.sort(Collator.getInstance(TURKISH));
        Set<String> resolved = new LinkedHashSet<>();
        for (String token : tokens) {
            String folded = TextSearch.fold(token);
            String match = known.stream().filter(k -> TextSearch.fold(k).equals(folded)).findFirst()
                    .orElseThrow(() -> new InvalidInputException("Bilinmeyen şehir: '" + token
                            + "'. Geçerli şehirler: " + String.join(", ", known) + "."));
            resolved.add(match);
        }
        return List.copyOf(resolved);
    }

    /**
     * Araç listesi verilmediyse o gün rezerve olmayan tüm müsait araçlar; verildiyse her biri (plaka ya da kimlik)
     * doğrulanır. Sonuç küçükten büyüğe sıralıdır (basit yöntemin First Fit sırası).
     */
    private List<Vehicle> resolveVehicles(List<String> requested, LocalDate date) {
        Set<Long> reserved = new LinkedHashSet<>(plans.findVehicleIdsUsedOn(date, VEHICLE_RESERVING));
        List<Vehicle> all = vehicles.findAll(Sort.by("plate"));
        List<Vehicle> selected;
        if (requested.stream().noneMatch(TextSearch::hasText)) {
            selected = all.stream()
                    .filter(v -> v.getStatus() == VehicleStatus.AVAILABLE && !reserved.contains(v.getId()))
                    .toList();
            if (selected.isEmpty()) {
                throw new InvalidInputException("Planlama için " + date + " günü müsait araç yok.");
            }
        } else {
            Map<Long, Vehicle> chosen = new LinkedHashMap<>();
            for (String token : requested) {
                if (!TextSearch.hasText(token)) {
                    continue;
                }
                Vehicle vehicle = findVehicle(all, token.trim());
                if (vehicle.getStatus() != VehicleStatus.AVAILABLE) {
                    throw new InvalidInputException(vehicle.getPlate() + " plakalı araç planlamaya alınamaz: "
                            + vehicle.getStatus().label() + ".");
                }
                if (reserved.contains(vehicle.getId())) {
                    throw new InvalidInputException(vehicle.getPlate() + " plakalı araç " + date
                            + " için onaylanmış başka bir planda.");
                }
                chosen.put(vehicle.getId(), vehicle);
            }
            selected = List.copyOf(chosen.values());
        }
        return selected.stream()
                .sorted(Comparator.comparingDouble(Vehicle::getMaxVolumeM3)
                        .thenComparingDouble(Vehicle::getMaxWeightKg)
                        .thenComparing(Vehicle::getPlate))
                .toList();
    }

    private static Vehicle findVehicle(List<Vehicle> all, String token) {
        String compact = token.replace(" ", "").toUpperCase(Locale.ROOT);
        boolean numeric = compact.chars().allMatch(Character::isDigit);
        return all.stream()
                .filter(v -> numeric
                        ? v.getId().toString().equals(compact)
                        : v.getPlate().replace(" ", "").toUpperCase(Locale.ROOT).equals(compact))
                .findFirst()
                .orElseThrow(() -> new InvalidInputException("Araç bulunamadı: '" + token
                        + "'. Plaka (ör. 35 DP 101) ya da araç kimliği verin."));
    }

    private PlanDetail save(Prepared prepared, PlanComparison comparison, String requestedBy) {
        RoutingPlan optimized = comparison.optimized();
        List<DroppedOrder> dropped = new ArrayList<>(prepared.insufficient());
        optimized.droppedOrderIds().forEach(id ->
                dropped.add(new DroppedOrder(id, prepared.orderNos().get(id), DropReason.CAPACITY)));
        dropped.sort(Comparator.comparing(DroppedOrder::orderNo));

        ShipmentPlan plan = new ShipmentPlan(prepared.deliveryDate(), prepared.cities(), requestedBy,
                optimized.metrics(), comparison.baseline().metrics(), dropped, LocalDateTime.now(clock));
        for (VehicleRoute route : optimized.routes()) {
            Shipment shipment = plan.addShipment(new Shipment(plan, vehicles.getReferenceById(route.vehicleId()),
                    route.weightKg(), route.volumeM3(), Math.round(route.distanceM() / 10.0) / 100.0));
            for (RouteStop stop : route.stops()) {
                shipment.addStop(customers.getReferenceById(stop.customerId()),
                        stop.orderIds().stream().sorted().map(orders::getReferenceById).toList());
            }
        }
        return PlanDetail.from(plans.save(plan));
    }

    // ------------------------------------------------------------------ sorgulama

    public PlanDetail get(long id) {
        return readTx.execute(status -> plans.findDetailedById(id)
                .map(PlanDetail::from)
                .orElseThrow(() -> new NotFoundException("Plan bulunamadı: " + id)));
    }

    public PageResponse<PlanSummary> list(int page, int size) {
        return readTx.execute(status ->
                PageResponse.of(plans.findAll(Paging.of(page, size, LIST_SORT)), PlanSummary::from));
    }
}
