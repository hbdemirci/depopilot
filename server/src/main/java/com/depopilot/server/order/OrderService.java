package com.depopilot.server.order;

import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.PageResponse;
import com.depopilot.server.common.Paging;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.order.OrderViews.OrderSummary;
import java.util.Locale;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderService {

    /** Önce teslim tarihi, aynı gün içinde EXPRESS önce, sonra sipariş no. */
    private static final Sort DEFAULT_SORT = Sort.by("dueDate", "priority", "orderNo");

    private final CustomerOrderRepository orders;

    public OrderService(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    public PageResponse<OrderSummary> search(OrderFilter filter, int page, int size) {
        var result = orders.findAll(filter.toSpecification(), Paging.of(page, size, DEFAULT_SORT));
        return PageResponse.of(result, OrderSummary::from);
    }

    public OrderDetail getByOrderNo(String orderNo) {
        String normalized = normalizeOrderNo(orderNo);
        return orders.findDetailedByOrderNo(normalized)
                .map(OrderDetail::from)
                .orElseThrow(() -> new NotFoundException("Sipariş bulunamadı: " + normalized));
    }

    /** "sp-10423", " SP-10423 " ve "10423" girdilerini "SP-10423" biçimine getirir. */
    public static String normalizeOrderNo(String orderNo) {
        String trimmed = orderNo.trim().toUpperCase(Locale.ROOT);
        return trimmed.chars().allMatch(Character::isDigit) ? "SP-" + trimmed : trimmed;
    }
}
