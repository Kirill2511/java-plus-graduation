package ru.practicum.ewm.events.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.practicum.ewm.error.NotFoundException;
import ru.practicum.ewm.events.dto.EventShortDto;
import ru.practicum.ewm.events.model.Event;
import ru.practicum.ewm.events.repository.EventRepository;
import ru.practicum.ewm.events.service.EventEnrichmentService;
import ru.practicum.ewm.internal.EventParticipationDto;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/events")
public class InternalEventController {
    private final EventRepository eventRepository;
    private final EventEnrichmentService enrichmentService;

    @GetMapping("/{eventId}/participation")
    public EventParticipationDto getParticipation(@PathVariable Long eventId) {
        Event event = getEvent(eventId);
        return EventParticipationDto.builder()
                .id(event.getId())
                .initiatorId(event.getInitiatorId())
                .state(event.getState())
                .participantLimit(event.getParticipantLimit())
                .requestModeration(event.getRequestModeration())
                .build();
    }

    @GetMapping("/{eventId}/short")
    public EventShortDto getEventShort(@PathVariable Long eventId) {
        return enrichmentService.toShortDtos(List.of(getEvent(eventId))).getFirst();
    }

    @GetMapping("/short")
    public List<EventShortDto> getEventsShort(@RequestParam List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return enrichmentService.toShortDtos(eventRepository.findAllByIdIn(ids));
    }

    private Event getEvent(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event with id=" + eventId + " was not found"));
    }
}
