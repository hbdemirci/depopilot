package com.depopilot.server.optimization.routing;

/** Planlamaya alınabilecek araç ve kapasitesi (kg, m³). */
public record VehicleCapacity(long vehicleId, double maxWeightKg, double maxVolumeM3) {

    public VehicleCapacity {
        if (!(maxWeightKg > 0) || !(maxVolumeM3 > 0)) {
            throw new IllegalArgumentException("Araç kapasitesi pozitif olmalı: " + vehicleId);
        }
    }
}
