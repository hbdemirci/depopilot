package com.depopilot.server.order;

import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.order.OrderViews.OrderSummary;
import com.depopilot.server.security.AccessGuard;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
class OrderController {

    private final OrderService orders;

    private final AccessGuard accessGuard;

    OrderController(OrderService orders, AccessGuard accessGuard) {
        this.orders = orders;
        this.accessGuard = accessGuard;
    }

    @GetMapping
    PageResponse<OrderSummary> search(@RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) OrderPriority priority,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) String orderNo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) int size) {
        var filter = new OrderFilter(status, priority, city, district, dueDate, customerId, orderNo);
        return orders.search(filter, page, size);
    }

    /** Müşteri yalnızca kendi siparişini görür; başkasınınki için de "bulunamadı" döner. */
    @GetMapping("/{orderNo}")
    OrderDetail get(@PathVariable String orderNo) {
        return orders.getVisibleOrder(orderNo, accessGuard.currentUser());
    }
}
