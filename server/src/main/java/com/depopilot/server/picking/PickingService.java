package com.depopilot.server.picking;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.common.ConflictException;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.ProductQuantity;
import com.depopilot.server.optimization.picking.PickPoint;
import com.depopilot.server.optimization.picking.PickRoute;
import com.depopilot.server.optimization.picking.PickRouteMethod;
import com.depopilot.server.optimization.picking.PickRouter;
import com.depopilot.server.optimization.picking.PickingLayout;
import com.depopilot.server.order.CustomerOrder;
import com.depopilot.server.order.CustomerOrderRepository;
import com.depopilot.server.order.OrderLine;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.picking.PickingViews.CancelledTasks;
import com.depopilot.server.picking.PickingViews.CompletedTask;
import com.depopilot.server.picking.PickingViews.MyPickTasks;
import com.depopilot.server.picking.PickingViews.PickListSummary;
import com.depopilot.server.picking.PickingViews.PickTaskView;
import com.depopilot.server.planning.Shipment;
import com.depopilot.server.planning.ShipmentPlan;
import com.depopilot.server.security.AppUser;
import com.depopilot.server.security.AppUserRepository;
import com.depopilot.server.security.CurrentUser;
import com.depopilot.server.security.Role;
import com.depopilot.server.warehouse.Location;
import com.depopilot.server.warehouse.MovementReason;
import com.depopilot.server.warehouse.Stock;
import com.depopilot.server.warehouse.StockMovement;
import com.depopilot.server.warehouse.StockMovementRepository;
import com.depopilot.server.warehouse.StockRepository;
import com.depopilot.server.warehouse.StockReservations;
import com.depopilot.server.warehouse.WarehouseLayout;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Toplama listeleri ve görevleri (spec 7.3, 10).
 *
 * <p><b>Liste üretimi (plan onayında):</b> her sefer için bir liste. Her sipariş kalemi raflara ayrılır: tek bir raf
 * kalemi karşılıyorsa paketleme istasyonuna en yakın olan seçilir; karşılamıyorsa en çok serbest stoğu olan raftan
 * başlanarak bölünür. Serbest stok = raftaki miktar − bekleyen görevlerin ayırdığı − bu onayda ayrılan. Görevler koridor
 * duyarlı en yakın komşu + 2-opt ile sıralanır ve yürüme mesafesi kaydedilir. Listeler, bitmemiş listesi en az olan
 * aktif toplayıcıya atanır (eşitlikte kullanıcı adı sırası).
 *
 * <p><b>Kilit sırası:</b> sipariş → görev → stok satırları (kimlik sırasıyla). Plan onayı ve iptal aynı sırayı izler;
 * eşzamanlı işlemler birbirini bekler, kilitlenmez.
 */
@Service
public class PickingService implements StockReservations {

    /** Depo geometrisi: ön çapraz koridor y = 0, paketleme istasyonu ön tarafın ortasında. */
    static final PickingLayout LAYOUT = new PickingLayout(0, WarehouseLayout.DEFAULT.backAisleY(),
            WarehouseLayout.DEFAULT.packingStationX());

    private final PickListRepository lists;
    private final PickTaskRepository tasks;
    private final StockRepository stocks;
    private final StockMovementRepository movements;
    private final AppUserRepository users;
    private final CustomerOrderRepository orders;
    private final Clock clock;
    private final PickRouter router = new PickRouter(LAYOUT);

    public PickingService(PickListRepository lists, PickTaskRepository tasks, StockRepository stocks,
            StockMovementRepository movements, AppUserRepository users, CustomerOrderRepository orders, Clock clock) {
        this.lists = lists;
        this.tasks = tasks;
        this.stocks = stocks;
        this.movements = movements;
        this.users = users;
        this.orders = orders;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ stok ayırma

    /** Bekleyen (henüz toplanmamış) görevlerin ürün başına ayırdığı miktar. */
    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> reservedByProduct(Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return tasks.sumByProduct(PickTaskStatus.TODO, productIds).stream()
                .collect(Collectors.toMap(ProductQuantity::productId, ProductQuantity::quantity));
    }

    // ------------------------------------------------------------------ liste üretimi

    /**
     * Onaylanan planın seferleri için toplama listelerini üretir ve toplayıcılara atar. Stok yetmezse ya da aktif
     * toplayıcı yoksa {@link ConflictException} fırlar (onay transaction'ı geri alınır).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<PickList> createPickLists(ShipmentPlan plan) {
        List<AppUser> pickers = users.findByRoleAndActiveTrueOrderByUsername(Role.PICKER);
        if (pickers.isEmpty()) {
            throw new ConflictException("Plan onaylanamadı: toplama listelerini atayacak aktif toplayıcı yok.");
        }
        List<OrderLine> allLines = plan.getShipments().stream().flatMap(s -> lines(s).stream()).toList();
        Set<Long> productIds = allLines.stream().map(l -> l.getProduct().getId())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Allocator allocator = new Allocator(stocks.findForUpdateByProductIds(productIds),
                tasks.sumByProductAndLocation(PickTaskStatus.TODO, productIds));

        Map<Long, Long> load = new HashMap<>();
        lists.countOpenByPicker().forEach(l -> load.put(l.pickerId(), l.openLists()));
        LocalDateTime now = LocalDateTime.now(clock);
        List<PickList> created = new ArrayList<>();
        for (Shipment shipment : plan.getShipments()) {
            List<Allocation> allocations = new ArrayList<>();
            for (OrderLine line : lines(shipment)) {
                allocations.addAll(allocator.allocate(line));
            }
            List<PickPoint> points = new ArrayList<>();
            for (int i = 0; i < allocations.size(); i++) {
                Location loc = allocations.get(i).location();
                points.add(new PickPoint(i, loc.getAisle().charAt(0) - 'A', loc.getX(), loc.getY()));
            }
            PickRoute route = router.route(points, PickRouteMethod.NEAREST_NEIGHBOR_2OPT);
            AppUser picker = leastLoaded(pickers, load);
            load.merge(picker.getId(), 1L, Long::sum);
            PickList list = new PickList(shipment, picker, route.distanceM(), now);
            for (long index : route.sequence()) {
                Allocation a = allocations.get((int) index);
                list.addTask(a.line(), a.location(), a.quantity());
            }
            created.add(lists.save(list));
        }
        return created;
    }

    private static List<OrderLine> lines(Shipment shipment) {
        return shipment.orders().stream()
                .flatMap(o -> o.getLines().stream().sorted(Comparator.comparing(OrderLine::getId)))
                .toList();
    }

    private static AppUser leastLoaded(List<AppUser> pickers, Map<Long, Long> load) {
        AppUser best = pickers.getFirst();
        for (AppUser candidate : pickers) {
            if (load.getOrDefault(candidate.getId(), 0L) < load.getOrDefault(best.getId(), 0L)) {
                best = candidate;
            }
        }
        return best;
    }

    private record Allocation(OrderLine line, Location location, int quantity) {
    }

    /** Raf stoklarını kalemlere ayırır; bu onayda ayrılan miktarı da düşerek ilerler. */
    private static final class Allocator {

        private final Map<Long, List<Stock>> stockByProduct = new HashMap<>();
        private final Map<Long, Long> free = new HashMap<>();

        Allocator(List<Stock> stockRows, List<LocationQuantity> reserved) {
            Map<String, Long> reservedAt = new HashMap<>();
            reserved.forEach(r -> reservedAt.put(r.productId() + ":" + r.locationId(), r.quantity()));
            for (Stock s : stockRows) {
                long productId = s.getProduct().getId();
                stockByProduct.computeIfAbsent(productId, k -> new ArrayList<>()).add(s);
                long available = s.getQuantity()
                        - reservedAt.getOrDefault(productId + ":" + s.getLocation().getId(), 0L);
                free.put(s.getId(), Math.max(0, available));
            }
        }

        List<Allocation> allocate(OrderLine line) {
            Product product = line.getProduct();
            int needed = line.getQuantity();
            List<Stock> candidates = stockByProduct.getOrDefault(product.getId(), List.of()).stream()
                    .filter(s -> free.get(s.getId()) > 0)
                    .toList();
            Comparator<Stock> byDistance = Comparator.comparingDouble(Allocator::distanceFromStation)
                    .thenComparing(s -> s.getLocation().getCode());
            var single = candidates.stream().filter(s -> free.get(s.getId()) >= needed).min(byDistance);
            if (single.isPresent()) {
                return List.of(take(line, single.get(), needed));
            }
            long total = candidates.stream().mapToLong(s -> free.get(s.getId())).sum();
            if (total < needed) {
                throw new ConflictException(("Plan onaylanamadı: %s (%s) için yeterli serbest stok yok: gereken %d, "
                        + "ayrılabilir %d. Stok öneriden sonra değişmiş olabilir; planı reddedip yeniden önerin.")
                        .formatted(product.getSku(), product.getName(), needed, total));
            }
            List<Stock> largestFirst = candidates.stream()
                    .sorted(Comparator.comparingLong((Stock s) -> free.get(s.getId())).reversed()
                            .thenComparing(byDistance))
                    .toList();
            List<Allocation> result = new ArrayList<>();
            int remaining = needed;
            for (Stock s : largestFirst) {
                int quantity = (int) Math.min(remaining, free.get(s.getId()));
                result.add(take(line, s, quantity));
                remaining -= quantity;
                if (remaining == 0) {
                    break;
                }
            }
            return result;
        }

        private Allocation take(OrderLine line, Stock stock, int quantity) {
            free.merge(stock.getId(), -(long) quantity, Long::sum);
            return new Allocation(line, stock.getLocation(), quantity);
        }

        private static double distanceFromStation(Stock s) {
            Location loc = s.getLocation();
            return LAYOUT.distanceFromStation(new PickPoint(0, loc.getAisle().charAt(0) - 'A', loc.getX(),
                    loc.getY()));
        }
    }

    // ------------------------------------------------------------------ toplayıcı

    /** Toplayıcının bitmemiş listeleri ve sıradaki en fazla {@code limit} bekleyen görevi. */
    @Transactional(readOnly = true)
    public MyPickTasks myTasks(CurrentUser picker, int limit) {
        List<PickListSummary> open = lists.findByPicker(picker.username(),
                List.of(PickListStatus.OPEN, PickListStatus.IN_PROGRESS)).stream().map(PickListSummary::from).toList();
        List<PickTaskView> todo = tasks.findTodoByPicker(picker.username(), PageRequest.of(0, limit)).stream()
                .map(PickTaskView::from).toList();
        return new MyPickTasks(open, todo, tasks.countTodoByPicker(picker.username()));
    }

    /**
     * Görevi tamamlar: raftan düşer, {@code PICK} hareketi yazar, siparişi ilerletir (ilk görevde PICKING, son görevde
     * PICKED). Başka toplayıcının görevi "bulunamadı" olur.
     */
    @Transactional
    public CompletedTask complete(long taskId, CurrentUser picker) {
        long orderId = tasks.findOrderIdForPicker(taskId, picker.username())
                .orElseThrow(() -> taskNotFound(taskId));
        CustomerOrder order = orders.findForUpdateById(orderId).orElseThrow(() -> taskNotFound(taskId));
        PickTask task = tasks.findForUpdateById(taskId).orElseThrow(() -> taskNotFound(taskId));
        switch (task.getStatus()) {
            case DONE -> throw new InvalidInputException("Görev #%d zaten tamamlanmış.".formatted(taskId));
            case CANCELLED -> throw new InvalidInputException("Görev #%d iptal edilmiş: %s siparişi iptal edildi."
                    .formatted(taskId, order.getOrderNo()));
            case TODO -> {
            }
        }
        Product product = task.getOrderLine().getProduct();
        Location location = task.getLocation();
        Stock stock = stocks.findForUpdateByProductIds(List.of(product.getId())).stream()
                .filter(s -> s.getLocation().getId().equals(location.getId()))
                .findFirst().orElse(null);
        int onHand = stock == null ? 0 : stock.getQuantity();
        if (onHand < task.getQuantity()) {
            throw new ConflictException(("Yetersiz stok: %s lokasyonunda %d adet %s var, görev %d adet istiyor. Görevi "
                    + "tamamlamayın; müdüre bildirin (stok sayımı/düzeltme gerekebilir).").formatted(location.getCode(),
                    onHand, product.getSku(), task.getQuantity()));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        stock.apply(-task.getQuantity());
        movements.save(new StockMovement(product, location, -task.getQuantity(), MovementReason.PICK,
                order.getOrderNo(), picker.username(), now));
        task.complete(now);

        boolean orderDone = tasks.findByOrderId(orderId).stream().noneMatch(t -> t.getStatus() == PickTaskStatus.TODO);
        if (orderDone) {
            order.transitionTo(OrderStatus.PICKED);
        } else if (order.getStatus() == OrderStatus.PLANNED) {
            order.transitionTo(OrderStatus.PICKING);
        }
        PickList list = task.getPickList();
        list.refreshStatus(now);

        PickTaskView next = tasks.findTodoByPicker(picker.username(), PageRequest.of(0, 1)).stream()
                .map(PickTaskView::from).findFirst().orElse(null);
        return new CompletedTask(PickTaskView.from(task), orderId, order.getStatus(), PickListSummary.from(list), next,
                tasks.countTodoByPicker(picker.username()));
    }

    private static NotFoundException taskNotFound(long taskId) {
        return new NotFoundException("Toplama görevi bulunamadı: " + taskId);
    }

    // ------------------------------------------------------------------ iptal

    /**
     * İptal edilen siparişin görevleri: bekleyenler CANCELLED olur, toplanmışlar ({@code DONE}) aynı rafa iade edilir
     * ({@code RETURN} hareketi). Sipariş çağıran tarafından önceden kilitlenmiş olmalıdır.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public CancelledTasks cancelTasks(CustomerOrder order, String cancelledBy) {
        List<PickTask> orderTasks = tasks.findForUpdateByOrderId(order.getId());
        if (orderTasks.isEmpty()) {
            return CancelledTasks.NONE;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        List<PickTask> picked = orderTasks.stream().filter(t -> t.getStatus() == PickTaskStatus.DONE).toList();
        int returnedQuantity = 0;
        if (!picked.isEmpty()) {
            Set<Long> productIds = picked.stream().map(t -> t.getOrderLine().getProduct().getId())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            List<Stock> rows = new ArrayList<>(stocks.findForUpdateByProductIds(productIds));
            for (PickTask task : picked) {
                Product product = task.getOrderLine().getProduct();
                Location location = task.getLocation();
                Stock stock = rows.stream()
                        .filter(s -> s.getProduct().getId().equals(product.getId())
                                && s.getLocation().getId().equals(location.getId()))
                        .findFirst()
                        .orElse(null);
                if (stock == null) {
                    stock = stocks.save(new Stock(product, location, 0));
                    rows.add(stock);
                }
                stock.apply(task.getQuantity());
                movements.save(new StockMovement(product, location, task.getQuantity(), MovementReason.RETURN,
                        order.getOrderNo(), cancelledBy, now));
                returnedQuantity += task.getQuantity();
            }
        }
        int cancelled = 0;
        Set<PickList> touched = new LinkedHashSet<>();
        for (PickTask task : orderTasks) {
            if (task.getStatus() == PickTaskStatus.TODO) {
                task.cancel();
                cancelled++;
            }
            touched.add(task.getPickList());
        }
        touched.forEach(l -> l.refreshStatus(now));
        return new CancelledTasks(cancelled, picked.size(), returnedQuantity);
    }
}
