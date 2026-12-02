package com.depopilot.server.simulator;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductRepository;
import com.depopilot.server.customer.CustomerRepository;
import com.depopilot.server.order.NewOrder;
import com.depopilot.server.order.NewOrder.NewOrderLine;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderService;
import com.depopilot.server.simulator.seed.OrderComposer;
import com.depopilot.server.simulator.seed.OrderComposer.ProductRef;
import com.depopilot.server.simulator.seed.SeedCatalog;
import com.depopilot.server.simulator.seed.SeedData.LineSeed;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Simülasyon sipariş üretici. {@code depopilot.simulator.enabled=true} iken belirli aralıklarla rastgele
 * sipariş oluşturur. Teslim tarihi bugün veya yarındır (saat 14:00'ten sonra yalnızca yarın).
 * Kendi tohumuyla çalışır; demo reset sonrası aynı sipariş dizisini üretir.
 */
@Component
public class OrderGenerator {

    private static final Logger log = LoggerFactory.getLogger(OrderGenerator.class);
    private static final int SAME_DAY_CUTOFF_HOUR = 14;

    private final CustomerRepository customers;
    private final ProductRepository products;
    private final OrderService orders;
    private final SimulationClock clock;
    private final SimulatorProperties properties;
    private Random random;

    public OrderGenerator(CustomerRepository customers, ProductRepository products, OrderService orders,
            SimulationClock clock, SimulatorProperties properties) {
        this.customers = customers;
        this.products = products;
        this.orders = orders;
        this.clock = clock;
        this.properties = properties;
        this.random = new Random(properties.randomSeed());
    }

    @Scheduled(fixedDelayString = "${depopilot.simulator.interval:PT60S}",
            initialDelayString = "${depopilot.simulator.interval:PT60S}")
    void tick() {
        if (properties.enabled()) {
            generate(properties.ordersPerTick());
        }
    }

    /** @return oluşturulan siparişlerin numaraları */
    public synchronized List<String> generate(int count) {
        List<Long> customerIds = customers.findAllIds();
        List<ProductRef> productRefs = products.findAll(Sort.by("id")).stream()
                .map(OrderGenerator::toRef)
                .toList();
        if (customerIds.isEmpty() || productRefs.isEmpty()) {
            log.warn("Sipariş üretilemedi: müşteri veya ürün yok.");
            return List.of();
        }
        OrderComposer composer = new OrderComposer(productRefs);
        List<String> created = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long customerId = customerIds.get(random.nextInt(customerIds.size()));
            OrderPriority priority = random.nextDouble() < 0.15 ? OrderPriority.EXPRESS : OrderPriority.NORMAL;
            LocalDate dueDate = nextDueDate();
            String note = random.nextDouble() < 0.10
                    ? SeedCatalog.BENIGN_NOTES.get(random.nextInt(SeedCatalog.BENIGN_NOTES.size()))
                    : null;
            List<NewOrderLine> lines = composer.compose(random).stream()
                    .map(OrderGenerator::toLine)
                    .toList();
            created.add(orders.create(new NewOrder(customerId, priority, dueDate, note, lines)).orderNo());
        }
        log.info("Simülatör {} sipariş üretti: {}", created.size(), created);
        return created;
    }

    /** Üreticiyi başlangıç tohumuna döndürür (demo reset). */
    public synchronized void reset() {
        random = new Random(properties.randomSeed());
    }

    private LocalDate nextDueDate() {
        LocalDate today = clock.today();
        if (clock.now().getHour() >= SAME_DAY_CUTOFF_HOUR) {
            return today.plusDays(1);
        }
        return random.nextBoolean() ? today : today.plusDays(1);
    }

    private static ProductRef toRef(Product p) {
        return new ProductRef(p.getId(), OrderComposer.sizeOf(p.getVolumeM3()));
    }

    private static NewOrderLine toLine(LineSeed line) {
        return new NewOrderLine(line.productId(), line.quantity());
    }
}
