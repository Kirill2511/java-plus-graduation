package ru.practicum.ewm.stats.analyzer.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.stats.analyzer.model.UserInteraction;
import ru.practicum.ewm.stats.analyzer.model.UserInteractionId;

import java.util.Collection;
import java.util.List;

public interface UserInteractionRepository extends JpaRepository<UserInteraction, UserInteractionId> {
    List<UserInteraction> findByUserId(Long userId);

    List<UserInteraction> findByUserIdOrderByLastInteractionAtDesc(Long userId, Pageable pageable);

    @Query("select interaction.eventId, sum(interaction.weight) "
            + "from UserInteraction interaction "
            + "where interaction.eventId in :eventIds "
            + "group by interaction.eventId")
    List<Object[]> sumWeightsByEventIds(@Param("eventIds") Collection<Long> eventIds);
}
