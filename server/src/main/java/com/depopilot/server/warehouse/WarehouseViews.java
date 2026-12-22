package com.depopilot.server.warehouse;

import com.depopilot.server.catalog.ProductCategory;
import java.util.List;

/** Depo özelliğinin REST/MCP'ye dönen DTO'ları. */
public final class WarehouseViews {

    private WarehouseViews() {
    }

    public record LocationView(Long id, String code, String aisle, int bay, int level, double x, double y) {

        public static LocationView from(Location l) {
            return new LocationView(l.getId(), l.getCode(), l.getAisle(), l.getBay(), l.getLevel(), l.getX(),
                    l.getY());
        }
    }

    public record LocationItem(String sku, String productName, int quantity) {
    }

    public record LocationDetail(LocationView location, List<LocationItem> items) {
    }

    public record StockEntryView(Long id, String sku, String productName, ProductCategory category,
            String categoryLabel, String locationCode, int quantity) {

        public static StockEntryView from(Stock s) {
            return new StockEntryView(s.getId(), s.getProduct().getSku(), s.getProduct().getName(),
                    s.getProduct().getCategory(), s.getProduct().getCategory().label(), s.getLocation().getCode(),
                    s.getQuantity());
        }
    }

    public record StockAtLocation(String locationCode, int quantity) {
    }

    /** Bir ürünün toplam stoğu ve hangi raflarda kaç adet olduğu. */
    public record ProductStockView(Long id, String sku, String name, ProductCategory category, String categoryLabel,
            int reorderLevel, long totalQuantity, boolean belowReorderLevel, List<StockAtLocation> locations) {

        ProductStockView withLocations(List<StockAtLocation> other) {
            return new ProductStockView(id, sku, name, category, categoryLabel, reorderLevel, totalQuantity,
                    belowReorderLevel, other);
        }
    }

    public record LowStockItem(String sku, String name, ProductCategory category, String categoryLabel,
            long totalQuantity, int reorderLevel, long shortage) {

        static LowStockItem from(LowStockRow row) {
            long total = row.totalQuantity();
            int reorder = row.reorderLevel();
            return new LowStockItem(row.sku(), row.name(), row.category(), row.category().label(), total, reorder,
                    reorder - total);
        }
    }
}
