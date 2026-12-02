package com.depopilot.server.fleet;

public record VehicleView(Long id, String plate, VehicleType type, String typeLabel, double maxWeightKg,
        double maxVolumeM3, VehicleStatus status, String statusLabel) {

    public static VehicleView from(Vehicle v) {
        return new VehicleView(v.getId(), v.getPlate(), v.getType(), v.getType().label(), v.getMaxWeightKg(),
                v.getMaxVolumeM3(), v.getStatus(), v.getStatus().label());
    }
}
