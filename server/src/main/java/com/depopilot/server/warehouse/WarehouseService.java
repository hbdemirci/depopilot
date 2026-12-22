package com.depopilot.server.warehouse;

import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductCategory;
import com.depopilot.server.catalog.ProductRepository;
import com.depopilot.server.catalog.ProductSpecifications;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.common.TextSearch;
import com.depopilot.server.warehouse.WarehouseViews.LocationDetail;
import com.depopilot.server.warehouse.WarehouseViews.LocationItem;
import com.depopilot.server.warehouse.WarehouseViews.LocationView;
import com.depopilot.server.warehouse.WarehouseViews.LowStockItem;
import com.depopilot.server.warehouse.WarehouseViews.ProductStockView;
import com.depopilot.server.warehouse.WarehouseViews.StockAtLocation;
import com.depopilot.server.warehouse.WarehouseViews.StockEntryView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class WarehouseService {

    private final LocationRepository locations;
    private final StockRepository stocks;
    private final ProductRepository products;

    public WarehouseService(LocationRepository locations, StockRepository stocks, ProductRepository products) {
        this.locations = locations;
        this.stocks = stocks;
        this.products = products;
    }

    public PageResponse<LocationView> locations(String aisle, int page, int size) {
        var pageable = Paging.of(page, size, Sort.by("code"));
        Page<Location> result = TextSearch.hasText(aisle)
                ? locations.findByAisle(aisle.trim().toUpperCase(Locale.ROOT), pageable)
                : locations.findAll(pageable);
        return PageResponse.of(result, LocationView::from);
    }

    public LocationDetail location(String code) {
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        Location location = locations.findByCode(normalized)
                .orElseThrow(() -> new NotFoundException("Lokasyon bulunamadı: " + normalized));
        List<LocationItem> items = stocks.findWithProductByLocationId(location.getId()).stream()
                .map(s -> new LocationItem(s.getProduct().getSku(), s.getProduct().getName(), s.getQuantity()))
                .toList();
        return new LocationDetail(LocationView.from(location), items);
    }

    public PageResponse<StockEntryView> stockEntries(String query, String locationCode, String aisle,
            ProductCategory category, int page, int size) {
        var result = stocks.findAll(StockSpecifications.matching(query, locationCode, aisle, category),
                Paging.of(page, size, Sort.by("location.code", "product.sku")));
        return PageResponse.of(result, StockEntryView::from);
    }

    /** Ürün başına toplam stok ve raf dağılımı (ürün araması + sayfalama). */
    public PageResponse<ProductStockView> productStock(String query, ProductCategory category, int page, int size) {
        Page<Product> result = products.findAll(ProductSpecifications.matching(query, category),
                Paging.of(page, size, Sort.by("sku")));
        Map<Long, List<Stock>> byProduct = stockByProduct(result.getContent());
        return PageResponse.of(result, p -> toProductStock(p, byProduct.getOrDefault(p.getId(), List.of())));
    }

    /** Raftaki ürünler. {@code locations} yalnızca bu raftaki miktarları, {@code totalQuantity} depo toplamını içerir. */
    public List<ProductStockView> shelfContents(ShelfCode shelf) {
        Map<Product, List<Stock>> onShelf = stocks.findStockedByShelf(shelf.aisle(), shelf.bay()).stream()
                .filter(s -> shelf.level() == null || s.getLocation().getLevel() == shelf.level())
                .collect(Collectors.groupingBy(Stock::getProduct, LinkedHashMap::new, Collectors.toList()));
        Map<Long, List<Stock>> everywhere = stockByProduct(List.copyOf(onShelf.keySet()));
        return onShelf.entrySet().stream()
                .map(e -> toProductStock(e.getKey(), everywhere.get(e.getKey().getId()))
                        .withLocations(stockAt(e.getValue())))
                .toList();
    }

    public ProductStockView productStockBySku(String sku) {
        Product product = products.findBySku(sku)
                .orElseThrow(() -> new NotFoundException("Ürün bulunamadı: " + sku));
        return toProductStock(product, stocks.findWithLocationByProductIds(List.of(product.getId())));
    }

    public List<LowStockItem> lowStock() {
        return stocks.findLowStock().stream().map(LowStockItem::from).toList();
    }

    private Map<Long, List<Stock>> stockByProduct(List<Product> page) {
        if (page.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = page.stream().map(Product::getId).toList();
        return stocks.findWithLocationByProductIds(ids).stream()
                .collect(Collectors.groupingBy(s -> s.getProduct().getId()));
    }

    private static ProductStockView toProductStock(Product p, List<Stock> productStocks) {
        long total = productStocks.stream().mapToLong(Stock::getQuantity).sum();
        return new ProductStockView(p.getId(), p.getSku(), p.getName(), p.getCategory(), p.getCategory().label(),
                p.getReorderLevel(), total, total < p.getReorderLevel(), stockAt(productStocks));
    }

    private static List<StockAtLocation> stockAt(List<Stock> stocks) {
        return stocks.stream().map(s -> new StockAtLocation(s.getLocation().getCode(), s.getQuantity())).toList();
    }
}
