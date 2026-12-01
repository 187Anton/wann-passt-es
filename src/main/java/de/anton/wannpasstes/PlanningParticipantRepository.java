package de.anton.wannpasstes;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PlanningParticipantRepository extends JpaRepository<PlanningParticipant, Long> {

    List<PlanningParticipant> findByPlanningIdOrderByJoinedAtAscIdAsc(String planningId);

    long countByPlanningId(String planningId);

    @Query("""
            select count(p) > 0 from PlanningParticipant p
            where p.planningId = :planningId and lower(p.name) = lower(:name)
            """)
    boolean existsByPlanningIdAndNameIgnoreCase(@Param("planningId") String planningId, @Param("name") String name);

    @Modifying
    @Query("delete from PlanningParticipant p where p.planningId in :planningIds")
    int deleteByPlanningIdIn(@Param("planningIds") Collection<String> planningIds);
}
