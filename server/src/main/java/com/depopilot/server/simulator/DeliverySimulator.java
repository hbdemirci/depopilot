package com.depopilot.server.simulator;

import com.depopilot.server.customer.Customer;
import com.depopilot.server.fleet.Vehicle;
import com.depopilot.server.fleet.VehicleRepository;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.optimization.geo.DistanceCalculator;
import com.depopilot.server.optimization.geo.GeoPoint;
import com.depopilot.server.order.CustomerOrder;
import com.depopilot.server.order.CustomerOrderRepository;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.planning.OptimizationProperties;
import com.depopilot.server.planning.Shipment;
import com.depopilot.server.planning.ShipmentRepository;
import com.depopilot.server.planning.ShipmentStatus;
import com.depopilot.server.planning.ShipmentStop;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Teslimat simülasyonu (spec 5: {@code LOADED → IN_TRANSIT → DELIVERED} geçişlerini simülatör zamanla ilerletir).
 * Onaylı planlardaki her sefer için, simülasyon saatine göre:
 * <ol>
 *   <li><b>Yükleme:</b> seferdeki (iptal edilmemiş) siparişlerin hepsi toplandıysa ({@code PICKED}) siparişler
 *       {@code LOADED} olur.</li>
 *   <li><b>Çıkış:</b> hepsi yüklendiyse ve teslim günü çıkış saati geldiyse sefer {@code IN_TRANSIT}, siparişler
 *       {@code IN_TRANSIT}, araç {@code ON_ROUTE} olur. Çıkış anı: sefer önceki çalışmada yüklenmişse planlanan çıkış
 *       saati, bu çalışmada yüklendiyse şimdiki zaman.</li>
 *   <li><b>Teslim:</b> durak varış zamanları çıkıştan itibaren yol mesafesi / ortalama hız + durak başına teslim
 *       süresiyle tahmin edilir; varış zamanı geçen duraktaki siparişler {@code DELIVERED} olur.</li>
 *   <li><b>Dönüş:</b> araç depoya dönüş zamanı geçince sefer {@code COMPLETED}, araç {@code AVAILABLE} olur.</li>
 * </ol>
 * Siparişlerin tamamı iptal edilmiş sefer, yola çıkmadan tamamlanır. Hesap deterministiktir: aynı saat ve veriyle aynı
 * sonucu üretir. Kilit sırası diğer işlemlerle aynıdır: siparişler → araç.
 */
@Component
public class DeliverySimulator {

    private static final Logger log = LoggerFactory.getLogger(DeliverySimulator.class);

    private final ShipmentRepository shipments;
    private final CustomerOrderRepository orders;
    private final VehicleRepository vehicles;
    private final SimulatorProperties properties;
    private final DistanceCalculator distances;
    private final GeoPoint depot;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DeliverySimulator(ShipmentRepository shipments, CustomerOrderRepository orders, VehicleRepository vehicles,
            SimulatorProperties properties, OptimizationProperties optimization, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.shipments = shipments;
        this.orders = orders;
        this.vehicles = vehicles;
        this.properties = properties;
        this.distances = new DistanceCalculator(optimization.roadFactor());
        this.depot = optimization.depotLocation();
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /**
     * Bir çalışmanın sonucu.
     *
     * @param loadedOrders      bu çalışmada yüklenen sipariş sayısı
     * @param departedShipments yola çıkan sefer sayısı
     * @param deliveredOrders   teslim edilen sipariş sayısı
     * @param completedShipments tamamlanan sefer sayısı
     */
    public record DeliveryReport(LocalDateTime at, int loadedOrders, int departedShipments, int deliveredOrders,
            int completedShipments) {

        boolean changedAnything() {
            return loadedOrders + departedShipments + deliveredOrders + completedShipments > 0;
        }
    }

    @Scheduled(fixedDelayString = "${depopilot.simulator.interval:PT60S}",
            initialDelayString = "${depopilot.simulator.interval:PT60S}")
    void tick() {
        if (properties.enabled()) {
            advance();
        }
    }

    /** Simülasyon saatine göre tüm aktif seferleri ilerletir. */
    public synchronized DeliveryReport advance() {
        DeliveryReport report = tx.execute(status -> {
            LocalDateTime now = LocalDateTime.now(clock);
            Counter counter = new Counter();
            for (Shipment shipment : shipments.findActive()) {
                advance(shipment, now, counter);
            }
            return new DeliveryReport(now.truncatedTo(ChronoUnit.MINUTES), counter.loaded, counter.departed,
                    counter.delivered, counter.completed);
        });
        if (report.changedAnything()) {
            log.info("Teslimat simülasyonu: {}", report);
        }
        return report;
    }

    private void advance(Shipment shipment, LocalDateTime now, Counter counter) {
        List<Long> orderIds = shipment.orders().stream().map(CustomerOrder::getId).toList();
        List<CustomerOrder> live = orders.findForUpdateByIdIn(orderIds).stream()
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED)
                .toList();
        if (shipment.getStatus() == ShipmentStatus.PLANNED) {
            if (live.isEmpty()) {
                shipment.complete(now);
                counter.completed++;
                return;
            }
            boolean loadedBefore = live.stream().allMatch(o -> o.getStatus() == OrderStatus.LOADED);
            if (!loadedBefore && live.stream().allMatch(o -> o.getStatus() == OrderStatus.PICKED
                    || o.getStatus() == OrderStatus.LOADED)) {
                for (CustomerOrder order : live) {
                    if (order.getStatus() == OrderStatus.PICKED) {
                        order.transitionTo(OrderStatus.LOADED);
                        counter.loaded++;
                    }
                }
            }
            LocalDateTime departure = shipment.getPlan().getDeliveryDate().atTime(properties.departureHour(), 0);
            boolean loaded = live.stream().allMatch(o -> o.getStatus() == OrderStatus.LOADED);
            if (!loaded || now.isBefore(departure)) {
                return;
            }
            shipment.depart(loadedBefore ? departure : now);
            live.forEach(o -> o.transitionTo(OrderStatus.IN_TRANSIT));
            vehicle(shipment).changeStatus(VehicleStatus.ON_ROUTE);
            counter.departed++;
        }
        deliver(shipment, live, now, counter);
    }

    /** Yoldaki seferin varış zamanı geçen duraklarını teslim eder; dönüş zamanı geçtiyse seferi kapatır. */
    private void deliver(Shipment shipment, List<CustomerOrder> live, LocalDateTime now, Counter counter) {
        Map<Long, CustomerOrder> byId = live.stream().collect(Collectors.toMap(CustomerOrder::getId,
                Function.identity()));
        LocalDateTime t = shipment.getDepartedAt();
        GeoPoint position = depot;
        for (ShipmentStop stop : shipment.getStops()) {
            List<CustomerOrder> stopOrders = stop.getOrders().stream().map(o -> byId.get(o.getId()))
                    .filter(o -> o != null).toList();
            if (stopOrders.isEmpty()) {
                continue; // durağın tüm siparişleri iptal edildi; uğranmaz
            }
            Customer customer = stop.getCustomer();
            GeoPoint target = new GeoPoint(customer.getLat(), customer.getLon());
            t = t.plus(travel(position, target));
            if (!t.isAfter(now)) {
                for (CustomerOrder order : stopOrders) {
                    if (order.getStatus() == OrderStatus.IN_TRANSIT) {
                        order.transitionTo(OrderStatus.DELIVERED);
                        counter.delivered++;
                    }
                }
            }
            t = t.plus(properties.serviceTimePerStop());
            position = target;
        }
        LocalDateTime returnAt = t.plus(travel(position, depot));
        if (!returnAt.isAfter(now)) {
            shipment.complete(returnAt);
            Vehicle vehicle = vehicle(shipment);
            if (vehicle.getStatus() == VehicleStatus.ON_ROUTE) {
                vehicle.changeStatus(VehicleStatus.AVAILABLE);
            }
            counter.completed++;
        }
    }

    private Duration travel(GeoPoint from, GeoPoint to) {
        double hours = distances.roadMeters(from, to) / 1000.0 / properties.averageSpeedKmh();
        return Duration.ofSeconds(Math.round(hours * 3600));
    }

    private Vehicle vehicle(Shipment shipment) {
        return vehicles.findForUpdateByIdIn(List.of(shipment.getVehicle().getId())).getFirst();
    }

    private static final class Counter {
        int loaded;
        int departed;
        int delivered;
        int completed;
    }
}
