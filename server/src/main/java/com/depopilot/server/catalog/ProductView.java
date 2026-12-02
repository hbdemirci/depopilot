package com.depopilot.server.catalog;

public record ProductView(Long id, String sku, String name, ProductCategory category, String categoryLabel,
        double weightKg, double volumeM3, int reorderLevel) {

    public static ProductView from(Product p) {
        return new ProductView(p.getId(), p.getSku(), p.getName(), p.getCategory(), p.getCategory().label(),
                p.getWeightKg(), p.getVolumeM3(), p.getReorderLevel());
    }
}
