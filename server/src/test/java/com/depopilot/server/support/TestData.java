package com.depopilot.server.support;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.catalog.ProductRepository;
import com.depopilot.server.customer.Customer;
import com.depopilot.server.customer.CustomerRepository;
import com.depopilot.server.fleet.Vehicle;
import com.depopilot.server.fleet.VehicleRepository;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleType;
import com.depopilot.server.order.CustomerOrder;
import com.depopilot.server.order.CustomerOrderRepository;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.security.AppUser;
import com.depopilot.server.security.AppUserRepository;
import com.depopilot.server.security.Role;
import com.depopilot.server.warehouse.Location;
import com.depopilot.server.warehouse.LocationRepository;
import com.depopilot.server.warehouse.Stock;
import com.depopilot.server.warehouse.StockRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Testler için kısa veri oluşturma yardımcıları. {@link IntegrationTest} tarafından bean olarak eklenir. */
public class TestData {

    private static final List<OrderStatus> HAPPY_PATH = List.of(OrderStatus.PLANNED, OrderStatus.PICKED,
            OrderStatus.LOADED, OrderStatus.IN_TRANSIT, OrderStatus.DELIVERED);

    private final ProductRepository products;
    private final LocationRepository locations;
    private final StockRepository stocks;
    private final CustomerRepository customers;
    private final CustomerOrderRepository orders;
    private final VehicleRepository vehicles;
    private final AppUserRepository users;

    public TestData(ProductRepository products, LocationRepository locations, StockRepository stocks,
            CustomerRepository customers, CustomerOrderRepository orders, VehicleRepository vehicles,
            AppUserRepository users) {
        this.products = products;
        this.locations = locations;
        this.stocks = stocks;
        this.customers = customers;
        this.orders = orders;
        this.vehicles = vehicles;
        this.users = users;
    }

    /** Giriş yapamayan (geçersiz şifre özetli) test kullanıcısı; ör. toplama listesi atanacak toplayıcı. */
    public AppUser user(String username, Role role) {
        return users.save(new AppUser(username, "test-hash-yok", username, role, null));
    }

    public Product product(String sku, String name, ProductCategory category, int reorderLevel) {
        return products.save(new Product(sku, name, category, 0.5, 0.002, reorderLevel));
    }

    public Product product(String sku, String name, double weightKg, double volumeM3) {
        return products.save(new Product(sku, name, ProductCategory.ELECTRONICS, weightKg, volumeM3, 5));
    }

    public Location location(String aisle, int bay, int level) {
        double x = (aisle.charAt(0) - 'A') * 3.0;
        double y = bay * 1.2;
        return locations.save(new Location(aisle, bay, level, x, y));
    }

    public Stock stock(Product product, Location location, int quantity) {
        return stocks.save(new Stock(product, location, quantity));
    }

    public Customer customer(String name, String city, String district) {
        return customers.save(new Customer(name, "Test Mah. 1. Sok. No:1", city, district, 38.42, 27.14));
    }

    public CustomerOrder order(String orderNo, Customer customer, OrderPriority priority, LocalDate dueDate,
            OrderStatus status, Product product, int quantity) {
        CustomerOrder order = new CustomerOrder(orderNo, customer, priority, dueDate, null,
                LocalDateTime.of(2026, 12, 1, 9, 0));
        order.addLine(product, quantity);
        advance(order, status);
        return orders.save(order);
    }

    public CustomerOrder save(CustomerOrder order) {
        return orders.save(order);
    }

    public Vehicle vehicle(String plate, VehicleType type, VehicleStatus status) {
        return vehicles.save(new Vehicle(plate, type, 1200, 10, status));
    }

    /** Siparişi normal akış üzerinden hedef duruma ilerletir. */
    private static void advance(CustomerOrder order, OrderStatus target) {
        if (target == OrderStatus.NEW) {
            return;
        }
        if (target == OrderStatus.CANCELLED) {
            order.transitionTo(OrderStatus.CANCELLED);
            return;
        }
        for (OrderStatus step : HAPPY_PATH) {
            order.transitionTo(step);
            if (step == target) {
                return;
            }
        }
        throw new IllegalArgumentException("Desteklenmeyen hedef durum: " + target);
    }
}
