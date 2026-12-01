package de.anton.wannpasstes;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PlanningRepository extends JpaRepository<Planning, String> {

    @EntityGraph(attributePaths = "participants")
    Optional<Planning> findWithParticipantsById(String id);

    List<Planning> findByExpiresAtBefore(Instant now);
}
