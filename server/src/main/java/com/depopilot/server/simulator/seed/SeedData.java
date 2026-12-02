package com.depopilot.server.simulator.seed;

import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.fleet.VehicleType;
import com.depopilot.server.order.OrderPriority;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.security.Role;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** {@link SeedGenerator} çıktısı. Kimlikler sabittir (1'den başlar), böylece aynı tohum aynı ID'leri üretir. */
public record SeedData(
        LocalDate referenceDate,
        List<ProductSeed> products,
        List<LocationSeed> locations,
        List<StockSeed> stocks,
        List<VehicleSeed> vehicles,
        List<CustomerSeed> customers,
        List<OrderSeed> orders,
        List<UserSeed> users) {

    public record ProductSeed(long id, String sku, String name, ProductCategory category, double weightKg,
            double volumeM3, int reorderLevel, SeedCatalog.Size size) {
    }

    public record LocationSeed(long id, String code, String aisle, int bay, int level, double x, double y) {
    }

    public record StockSeed(long id, long productId, long locationId, int quantity) {
    }

    public record VehicleSeed(long id, String plate, VehicleType type, double maxWeightKg, double maxVolumeM3,
            VehicleStatus status) {
    }

    public record CustomerSeed(long id, String name, String address, String city, String district, double lat,
            double lon) {
    }

    public record OrderSeed(long id, String orderNo, long customerId, OrderStatus status, OrderPriority priority,
            LocalDate dueDate, String note, LocalDateTime createdAt, List<LineSeed> lines) {
    }

    public record LineSeed(long productId, int quantity) {
    }

    /** Demo kullanıcısı (şifre seed'e dahil değildir; yükleyici {@code .env}'den okur). */
    public record UserSeed(String username, String fullName, Role role, Long customerId) {
    }
}
