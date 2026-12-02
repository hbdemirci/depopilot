package com.depopilot.server.catalog;

import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
class ProductController {

    private final CatalogService catalog;

    ProductController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    PageResponse<ProductView> search(@RequestParam(required = false) String q,
            @RequestParam(required = false) ProductCategory category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return catalog.search(q, category, page, size);
    }

    @GetMapping("/{sku}")
    ProductView get(@PathVariable String sku) {
        return catalog.getBySku(sku);
    }
}
