package com.depopilot.server.catalog;

import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogService {

    private final ProductRepository products;

    public CatalogService(ProductRepository products) {
        this.products = products;
    }

    public PageResponse<ProductView> search(String query, ProductCategory category, int page, int size) {
        var result = products.findAll(ProductSpecifications.matching(query, category),
                Paging.of(page, size, Sort.by("sku")));
        return PageResponse.of(result, ProductView::from);
    }

    public ProductView getBySku(String sku) {
        return products.findBySku(sku)
                .map(ProductView::from)
                .orElseThrow(() -> new NotFoundException("Ürün bulunamadı: " + sku));
    }
}
