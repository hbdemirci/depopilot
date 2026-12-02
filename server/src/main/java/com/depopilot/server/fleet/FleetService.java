package com.depopilot.server.fleet;

import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FleetService {

    private static final Sort BY_PLATE = Sort.by("plate");

    private final VehicleRepository vehicles;

    public FleetService(VehicleRepository vehicles) {
        this.vehicles = vehicles;
    }

    /** Araçları plakaya göre sıralı döner; {@code status} null ise tümü. */
    public List<VehicleView> list(VehicleStatus status) {
        List<Vehicle> result = status == null ? vehicles.findAll(BY_PLATE) : vehicles.findByStatus(status, BY_PLATE);
        return result.stream().map(VehicleView::from).toList();
    }
}
