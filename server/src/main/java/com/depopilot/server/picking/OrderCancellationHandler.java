package com.depopilot.server.picking;

import com.depopilot.server.approval.ActionHandler;
import com.depopilot.server.approval.ActionType;
import com.depopilot.server.approval.PendingAction;
import com.depopilot.server.order.CancelOrderPayload;
import com.depopilot.server.order.OrderCancellationService;
import com.depopilot.server.order.OrderCancellationService.Cancelled;
import com.depopilot.server.picking.PickingViews.CancelledTasks;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code CANCEL_ORDER} onayı: sipariş CANCELLED olur (yalnızca yüklemeden önce); bekleyen toplama görevleri iptal
 * edilir, toplanmış kalemler rafa iade edilir ({@code RETURN} stok hareketi).
 */
@Component
public class OrderCancellationHandler implements ActionHandler<CancelOrderPayload> {

    private final OrderCancellationService cancellations;
    private final PickingService picking;

    public OrderCancellationHandler(OrderCancellationService cancellations, PickingService picking) {
        this.cancellations = cancellations;
        this.picking = picking;
    }

    @Override
    public ActionType type() {
        return ActionType.CANCEL_ORDER;
    }

    @Override
    public Class<CancelOrderPayload> payloadType() {
        return CancelOrderPayload.class;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String approve(CancelOrderPayload payload, PendingAction action, String approvedBy) {
        Cancelled cancelled = cancellations.cancel(payload.orderId());
        CancelledTasks tasks = picking.cancelTasks(cancelled.order(), approvedBy);
        StringBuilder note = new StringBuilder("%s iptal edildi (önceki durum: %s).".formatted(
                cancelled.order().getOrderNo(), cancelled.previousStatus().label()));
        if (tasks.cancelledTasks() > 0) {
            note.append(" %d bekleyen toplama görevi iptal edildi.".formatted(tasks.cancelledTasks()));
        }
        if (tasks.returnedTasks() > 0) {
            note.append(" Toplanmış %d kalem (%d adet) rafa iade edildi.".formatted(tasks.returnedTasks(),
                    tasks.returnedQuantity()));
        }
        return note.toString();
    }
}
