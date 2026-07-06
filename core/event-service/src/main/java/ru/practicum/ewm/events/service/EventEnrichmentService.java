package ru.practicum.ewm.events.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.practicum.ewm.events.dto.EventFullDto;
import ru.practicum.ewm.events.dto.EventShortDto;
import ru.practicum.ewm.events.mapper.EventMapper;
import ru.practicum.ewm.events.model.Event;
import ru.practicum.ewm.internal.EventRequestCountDto;
import ru.practicum.ewm.internal.client.RequestClient;
import ru.practicum.ewm.internal.client.UserClient;
import ru.practicum.ewm.user.dto.UserShortDto;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventEnrichmentService {
    private final UserClient userClient;
    private final RequestClient requestClient;

    public List<EventShortDto> toShortDtos(List<Event> events) {
        return toShortDtos(events, Map.of());
    }

    public List<EventShortDto> toShortDtos(List<Event> events, Map<Long, Long> views) {
        return toShortDtos(events, views, getConfirmedCounts(events.stream().map(Event::getId).toList()));
    }

    public List<EventShortDto> toShortDtos(List<Event> events, Map<Long, Long> views, Map<Long, Long> counts) {
        Map<Long, UserShortDto> users = getUsers(events.stream().map(Event::getInitiatorId).toList());
        return events.stream()
                .map(event -> EventMapper.toEventShortDto(
                        event,
                        users.getOrDefault(event.getInitiatorId(), userStub(event.getInitiatorId())),
                        counts.getOrDefault(event.getId(), 0L),
                        views.getOrDefault(event.getId(), event.getViews())))
                .toList();
    }

    public EventFullDto toFullDto(Event event) {
        return toFullDto(event, event.getViews());
    }

    public List<EventFullDto> toFullDtos(List<Event> events) {
        Map<Long, UserShortDto> users = getUsers(events.stream().map(Event::getInitiatorId).toList());
        Map<Long, Long> counts = getConfirmedCounts(events.stream().map(Event::getId).toList());
        return events.stream()
                .map(event -> EventMapper.toEventFullDto(
                        event,
                        users.getOrDefault(event.getInitiatorId(), userStub(event.getInitiatorId())),
                        counts.getOrDefault(event.getId(), 0L),
                        event.getViews()))
                .toList();
    }

    public EventFullDto toFullDto(Event event, long views) {
        UserShortDto user = getUsers(List.of(event.getInitiatorId()))
                .getOrDefault(event.getInitiatorId(), userStub(event.getInitiatorId()));
        long confirmedRequests = getConfirmedCounts(List.of(event.getId())).getOrDefault(event.getId(), 0L);
        return EventMapper.toEventFullDto(event, user, confirmedRequests, views);
    }

    public Map<Long, Long> getConfirmedCounts(Collection<Long> eventIds) {
        List<Long> ids = eventIds.stream().distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            return requestClient.getConfirmedCounts(ids).stream()
                    .collect(Collectors.toMap(EventRequestCountDto::getEventId, EventRequestCountDto::getConfirmedRequests));
        } catch (Exception e) {
            log.warn("Failed to fetch confirmed request counts for events {}: {}", ids, e.getMessage());
            return ids.stream().collect(Collectors.toMap(Function.identity(), ignored -> 0L));
        }
    }

    public boolean isAvailable(Event event, long confirmedRequests) {
        return event.getParticipantLimit() == 0 || confirmedRequests < event.getParticipantLimit();
    }

    private Map<Long, UserShortDto> getUsers(Collection<Long> userIds) {
        List<Long> ids = userIds.stream().distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            return userClient.getUsers(ids).stream()
                    .collect(Collectors.toMap(UserShortDto::getId, Function.identity()));
        } catch (Exception e) {
            log.warn("Failed to fetch user shorts for ids {}: {}", ids, e.getMessage());
            return ids.stream().collect(Collectors.toMap(Function.identity(), this::userStub));
        }
    }

    private UserShortDto userStub(Long userId) {
        UserShortDto user = new UserShortDto();
        user.setId(userId);
        user.setName("");
        return user;
    }
}
