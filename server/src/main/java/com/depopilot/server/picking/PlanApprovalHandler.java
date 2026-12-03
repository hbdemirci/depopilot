package com.depopilot.server.picking;

import com.depopilot.server.approval.ActionHandler;
import com.depopilot.server.approval.ActionStatus;
import com.depopilot.server.approval.ActionType;
import com.depopilot.server.approval.PendingAction;
import com.depopilot.server.planning.PlanApprovalPayload;
import com.depopilot.server.planning.PlanStatus;
import com.depopilot.server.planning.PlanningService;
import com.depopilot.server.planning.ShipmentPlan;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code APPROVE_PLAN} onayı: plan APPROVED ve siparişler PLANNED olur (planlama), ardından her sefer için toplama
 * listesi üretilip toplayıcılara atanır. Herhangi bir adım çakışırsa (bayat plan, yetersiz stok, toplayıcı yok)
 * hepsi geri alınır. Red ya da süre dolumu planı REJECTED / EXPIRED yapar.
 */
@Component
public class PlanApprovalHandler implements ActionHandler<PlanApprovalPayload> {

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private final PlanningService planning;
    private final PickingService picking;

    public PlanApprovalHandler(PlanningService planning, PickingService picking) {
        this.planning = planning;
        this.picking = picking;
    }

    @Override
    public ActionType type() {
        return ActionType.APPROVE_PLAN;
    }

    @Override
    public Class<PlanApprovalPayload> payloadType() {
        return PlanApprovalPayload.class;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String approve(PlanApprovalPayload payload, PendingAction action, String approvedBy) {
        ShipmentPlan plan = planning.approve(payload.planId(), approvedBy);
        List<PickList> lists = picking.createPickLists(plan);
        String assignments = lists.stream()
                .map(l -> "%s (%s, %d görev, %s m)".formatted(l.getPicker().getUsername(),
                        l.getShipment().getVehicle().getPlate(), l.getTasks().size(),
                        String.format(TURKISH, "%.1f", l.getWalkingDistanceM())))
                .collect(Collectors.joining(", "));
        return "Plan #%d onaylandı: %d sipariş 'Planlandı' durumuna geçti; %d toplama listesi oluşturuldu: %s."
                .formatted(plan.getId(), plan.orders().size(), lists.size(), assignments);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void closed(PlanApprovalPayload payload, PendingAction action, ActionStatus status) {
        planning.close(payload.planId(), status == ActionStatus.REJECTED ? PlanStatus.REJECTED : PlanStatus.EXPIRED);
    }
}
