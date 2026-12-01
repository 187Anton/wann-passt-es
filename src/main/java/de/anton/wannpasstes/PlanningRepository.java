package de.anton.wannpasstes;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface PlanningRepository extends JpaRepository<Planning, String> {

    List<Planning> findByExpiresAtLessThanEqual(Instant time);
}
