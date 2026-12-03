package com.depopilot.server.order;

import com.depopilot.server.approval.ActionType;
import com.depopilot.server.approval.ApprovalRequests;
import com.depopilot.server.approval.PendingAction;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.common.ConflictException;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.order.OrderViews.OrderDetail;
import com.depopilot.server.security.CurrentUser;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sipariş iptali (spec 6.3): talep oluşturur ve onaylanan iptali uygular. Müşteri yalnızca kendi siparişi için talep
 * açabilir; başkasının siparişi "bulunamadı" olur. İptal yalnızca yüklemeden önce mümkündür. Toplama görevlerinin
 * iptali ve toplanmış kalemlerin rafa iadesi toplama modülündeki onay işleyicisindedir.
 */
@Service
public class OrderCancellationService {

    private final OrderService orders;
    private final CustomerOrderRepository repository;
    private final ApprovalRequests approvals;

    public OrderCancellationService(OrderService orders, CustomerOrderRepository repository,
            ApprovalRequests approvals) {
        this.orders = orders;
        this.repository = repository;
        this.approvals = approvals;
    }

    /**
     * @param action           bekleyen iptal talebi
     * @param alreadyRequested sipariş için zaten bekleyen bir talep vardı; yenisi açılmadı
     */
    public record CancellationRequest(PendingAction action, long orderId, String orderNo, boolean alreadyRequested) {
    }

    @Transactional
    public CancellationRequest request(String orderNo, String reason, CurrentUser user, Requester requester) {
        OrderDetail order = orders.getVisibleOrder(orderNo, user);
        if (!order.status().isCancellable()) {
            throw new InvalidInputException(notCancellable(order.orderNo(), order.status()));
        }
        String cleanReason = ApprovalRequests.requireReason(reason);
        Optional<PendingAction> pending = approvals.findPending(ActionType.CANCEL_ORDER, "orderId", order.id());
        if (pending.isPresent()) {
            return new CancellationRequest(pending.get(), order.id(), order.orderNo(), true);
        }
        var c = order.customer();
        String summary = "Sipariş iptali: %s (%s, %s / %s); şu anki durum: %s, teslim tarihi %s.".formatted(
                order.orderNo(), c.name(), c.district(), c.city(), order.statusLabel(), order.dueDate());
        return new CancellationRequest(approvals.create(ActionType.CANCEL_ORDER,
                new CancelOrderPayload(order.id(), order.orderNo(), cleanReason), summary, requester), order.id(),
                order.orderNo(), false);
    }

    /** Sipariş için en son açılmış iptal talebi (durumu ne olursa olsun). */
    @Transactional(readOnly = true)
    public Optional<PendingAction> latestRequest(long orderId) {
        return approvals.findLatest(ActionType.CANCEL_ORDER, "orderId", orderId);
    }

    /**
     * Onaylanan iptali uygular: siparişi kilitler, hâlâ iptal edilebilir olduğunu doğrular ve CANCELLED yapar.
     *
     * @return iptal edilen sipariş ve önceki durumu
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Cancelled cancel(long orderId) {
        CustomerOrder order = repository.findForUpdateById(orderId)
                .orElseThrow(() -> new ConflictException("İptal edilecek sipariş artık yok: " + orderId));
        OrderStatus before = order.getStatus();
        if (!before.isCancellable()) {
            throw new ConflictException(notCancellable(order.getOrderNo(), before) + " Talebi reddedin.");
        }
        order.transitionTo(OrderStatus.CANCELLED);
        return new Cancelled(order, before);
    }

    public record Cancelled(CustomerOrder order, OrderStatus previousStatus) {
    }

    private static String notCancellable(String orderNo, OrderStatus status) {
        return "%s iptal edilemez: sipariş '%s' durumunda. Siparişler yalnızca yüklenmeden önce iptal edilebilir."
                .formatted(orderNo, status.label());
    }
}
