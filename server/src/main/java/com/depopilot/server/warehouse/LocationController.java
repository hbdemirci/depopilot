package com.depopilot.server.warehouse;

import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.warehouse.WarehouseViews.LocationDetail;
import com.depopilot.server.warehouse.WarehouseViews.LocationView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/locations")
class LocationController {

    private final WarehouseService warehouse;

    LocationController(WarehouseService warehouse) {
        this.warehouse = warehouse;
    }

    @GetMapping
    PageResponse<LocationView> list(@RequestParam(required = false) String aisle,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        return warehouse.locations(aisle, page, size);
    }

    @GetMapping("/{code}")
    LocationDetail get(@PathVariable String code) {
        return warehouse.location(code);
    }
}
