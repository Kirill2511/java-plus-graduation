package ru.practicum.ewm.request.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.internal.EventRequestCountDto;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.StatusRequest;

import java.util.List;

public interface RequestRepository extends JpaRepository<Request, Long> {
    List<Request> findAllByRequesterId(long requesterId);

    List<Request> findAllByEventId(long eventId);

    List<Request> findAllByIdInAndEventId(List<Long> ids, Long eventId);

    boolean existsByRequesterIdAndEventId(Long requesterId, Long eventId);

    boolean existsByRequesterIdAndEventIdAndStatus(Long requesterId, Long eventId, StatusRequest status);

    long countByEventIdAndStatus(long eventId, StatusRequest status);

    @Query("""
            select new ru.practicum.ewm.internal.EventRequestCountDto(r.eventId, count(r))
            from Request r
            where r.eventId in :eventIds and r.status = :status
            group by r.eventId
            """)
    List<EventRequestCountDto> countByEventIdsAndStatus(@Param("eventIds") List<Long> eventIds,
                                                        @Param("status") StatusRequest status);
}
