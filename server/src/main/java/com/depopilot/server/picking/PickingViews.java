package com.depopilot.server.picking;

import com.depopilot.server.order.OrderLine;
import com.depopilot.server.order.OrderStatus;
import com.depopilot.server.planning.Shipment;
import java.time.LocalDate;
import java.util.List;

/** Toplama modülünün okuma modelleri (transaction içinde entity'lerden üretilir). */
public final class PickingViews {

    private PickingViews() {
    }

    /** Toplama listesinin özeti ve ilerlemesi. */
    public record PickListSummary(long id, long shipmentId, long planId, String vehiclePlate, LocalDate deliveryDate,
            String picker, PickListStatus status, String statusLabel, int taskCount, int doneCount,
            int remainingCount, double walkingDistanceM) {

        public static PickListSummary from(PickList list) {
            Shipment shipment = list.getShipment();
            return new PickListSummary(list.getId(), shipment.getId(), shipment.getPlan().getId(),
                    shipment.getVehicle().getPlate(), shipment.getPlan().getDeliveryDate(),
                    list.getPicker().getUsername(), list.getStatus(), list.getStatus().label(),
                    list.getTasks().size(), (int) list.count(PickTaskStatus.DONE),
                    (int) list.count(PickTaskStatus.TODO), list.getWalkingDistanceM());
        }
    }

    /** Tek bir toplama görevi: hangi raftan, hangi üründen, kaç adet, hangi sipariş için. */
    public record PickTaskView(long taskId, long pickListId, int sequence, String locationCode, String sku,
            String productName, int quantity, String orderNo, PickTaskStatus status, String statusLabel) {

        public static PickTaskView from(PickTask task) {
            OrderLine line = task.getOrderLine();
            return new PickTaskView(task.getId(), task.getPickList().getId(), task.getSequence(),
                    task.getLocation().getCode(), line.getProduct().getSku(), line.getProduct().getName(),
                    task.getQuantity(), line.getOrder().getOrderNo(), task.getStatus(), task.getStatus().label());
        }
    }

    /**
     * Toplayıcının bitmemiş listeleri ve sıradaki bekleyen görevleri.
     *
     * @param tasks     en fazla istenen sayıda bekleyen görev: önce liste, liste içinde optimize edilmiş sıra
     * @param totalTodo toplayıcının tüm bekleyen görev sayısı
     */
    public record MyPickTasks(List<PickListSummary> lists, List<PickTaskView> tasks, long totalTodo) {
    }

    /**
     * Tamamlanan görevin sonucu.
     *
     * @param orderStatus   siparişin görev sonrası durumu (PICKING ya da son görevse PICKED)
     * @param next          toplayıcının sıradaki bekleyen görevi; yoksa {@code null}
     * @param remainingTodo toplayıcının kalan bekleyen görev sayısı
     */
    public record CompletedTask(PickTaskView task, long orderId, OrderStatus orderStatus, PickListSummary list,
            PickTaskView next, long remainingTodo) {
    }

    /**
     * Sipariş iptalinin toplama tarafındaki etkisi.
     *
     * @param cancelledTasks     iptal edilen bekleyen görev sayısı
     * @param returnedTasks      rafa iade edilen (toplanmış) görev sayısı
     * @param returnedQuantity   iade edilen toplam adet
     */
    public record CancelledTasks(int cancelledTasks, int returnedTasks, int returnedQuantity) {

        static final CancelledTasks NONE = new CancelledTasks(0, 0, 0);
    }
}
