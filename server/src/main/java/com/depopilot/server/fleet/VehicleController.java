package com.depopilot.server.fleet;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vehicles")
class VehicleController {

    private final FleetService fleet;

    VehicleController(FleetService fleet) {
        this.fleet = fleet;
    }

    @GetMapping
    List<VehicleView> list(@RequestParam(required = false) VehicleStatus status) {
        return fleet.list(status);
    }
}
