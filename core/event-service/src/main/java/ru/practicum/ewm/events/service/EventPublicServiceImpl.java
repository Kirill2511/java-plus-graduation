package ru.practicum.ewm.events.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.client.RecommendationDto;
import ru.practicum.client.StatsClient;
import ru.practicum.ewm.error.BadRequestException;
import ru.practicum.ewm.error.NotFoundException;
import ru.practicum.ewm.events.dto.EventFullDto;
import ru.practicum.ewm.events.dto.EventShortDto;
import ru.practicum.ewm.events.model.Event;
import ru.practicum.ewm.events.model.EventSort;
import ru.practicum.ewm.events.model.EventState;
import ru.practicum.ewm.events.repository.EventRepository;
import ru.practicum.ewm.events.repository.EventSpecification;
import ru.practicum.ewm.internal.client.RequestClient;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventPublicServiceImpl implements EventPublicService {
    private final EventRepository eventRepository;
    private final StatsClient statsClient;
    private final EventEnrichmentService enrichmentService;
    private final RequestClient requestClient;

    @Override
    public List<EventShortDto> getPublicEvents(String text, List<Long> categories, Boolean paid,
            LocalDateTime rangeStart, LocalDateTime rangeEnd, Boolean onlyAvailable,
            EventSort sort, int from, int size) {
        int page = from / size;

        Pageable pageable = (sort == EventSort.EVENT_DATE)
                ? PageRequest.of(page, size, Sort.by("eventDate").ascending())
                : PageRequest.of(page, size);

        if (rangeStart != null && rangeEnd != null && rangeEnd.isBefore(rangeStart)) {
            throw new BadRequestException("rangeEnd must not be before rangeStart");
        }

        LocalDateTime effectiveStart = rangeStart != null ? rangeStart : LocalDateTime.now();

        Specification<Event> spec = Specification
                .where(EventSpecification.hasState(EventState.PUBLISHED))
                .and(EventSpecification.hasText(text))
                .and(EventSpecification.hasCategories(categories))
                .and(EventSpecification.hasPaid(paid))
                .and(EventSpecification.eventDateAfter(effectiveStart))
                .and(EventSpecification.eventDateBefore(rangeEnd))
                .and(EventSpecification.isAvailable(onlyAvailable));

        List<Event> events = eventRepository.findAll(spec, pageable).getContent();
        Map<Long, Long> countsMap = enrichmentService.getConfirmedCounts(events.stream().map(Event::getId).toList());

        if (Boolean.TRUE.equals(onlyAvailable)) {
            events = events.stream()
                    .filter(event -> enrichmentService.isAvailable(event, countsMap.getOrDefault(event.getId(), 0L)))
                    .toList();
        }

        List<EventShortDto> result = enrichmentService.toShortDtos(
                events,
                enrichmentService.getRatings(events.stream().map(Event::getId).toList()),
                countsMap);

        if (sort == EventSort.RATING || sort == EventSort.VIEWS) {
            result.sort(Comparator.comparingDouble(this::ratingOf).reversed());
        }

        return result;
    }

    @Override
    public EventFullDto getPublicEventById(Long eventId, Long userId) {
        Event event = getPublishedEvent(eventId);
        sendView(userId, eventId);
        return enrichmentService.toFullDto(event);
    }

    @Override
    public List<EventShortDto> getRecommendationsForUser(Long userId, int maxResults) {
        List<RecommendationDto> recommendations = statsClient.getRecommendationsForUser(userId, maxResults);
        if (recommendations.isEmpty()) {
            return List.of();
        }

        List<Long> eventIds = recommendations.stream().map(RecommendationDto::eventId).toList();
        Map<Long, Double> scores = recommendations.stream()
                .collect(Collectors.toMap(RecommendationDto::eventId, RecommendationDto::score, (left, right) -> left,
                        LinkedHashMap::new));
        Map<Long, Event> events = eventRepository.findAllByIdIn(eventIds).stream()
                .filter(event -> event.getState() == EventState.PUBLISHED)
                .collect(Collectors.toMap(Event::getId, Function.identity()));

        List<Event> orderedEvents = eventIds.stream()
                .map(events::get)
                .filter(event -> event != null)
                .toList();

        return enrichmentService.toShortDtos(
                orderedEvents,
                scores,
                enrichmentService.getConfirmedCounts(eventIds));
    }

    @Override
    public void likeEvent(Long eventId, Long userId) {
        getPublishedEvent(eventId);
        if (!Boolean.TRUE.equals(requestClient.hasConfirmedRequest(userId, eventId))) {
            throw new BadRequestException("User can like only visited events");
        }
        try {
            statsClient.sendLike(userId, eventId);
        } catch (Exception exception) {
            log.warn("Failed to send LIKE action for user={} event={}: {}", userId, eventId, exception.getMessage());
        }
    }

    private Event getPublishedEvent(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event with id=" + eventId + " was not found"));

        if (event.getState() != EventState.PUBLISHED) {
            throw new NotFoundException("Event with id=" + eventId + " was not found");
        }
        return event;
    }

    private void sendView(Long userId, Long eventId) {
        try {
            statsClient.sendView(userId, eventId);
        } catch (Exception exception) {
            log.warn("Failed to send VIEW action for user={} event={}: {}", userId, eventId, exception.getMessage());
        }
    }

    private double ratingOf(EventShortDto event) {
        return event.getRating() != null ? event.getRating() : 0.0;
    }
}
