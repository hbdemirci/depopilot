package com.depopilot.server.fleet;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    Optional<Vehicle> findByPlate(String plate);

    List<Vehicle> findByStatus(VehicleStatus status, Sort sort);

    /** Araçları kimlik sırasıyla kilitler (plan onayında aynı aracın aynı güne iki kez ayrılmasını önler). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where v.id in :ids order by v.id")
    List<Vehicle> findForUpdateByIdIn(Collection<Long> ids);
}
