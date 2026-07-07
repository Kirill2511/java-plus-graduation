package ru.practicum.ewm.request.service;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.client.StatsClient;
import ru.practicum.ewm.error.ConflictException;
import ru.practicum.ewm.error.NotFoundException;
import ru.practicum.ewm.events.dto.EventRequestStatusUpdateRequest;
import ru.practicum.ewm.events.dto.EventRequestStatusUpdateResult;
import ru.practicum.ewm.events.model.EventState;
import ru.practicum.ewm.internal.EventParticipationDto;
import ru.practicum.ewm.internal.EventRequestCountDto;
import ru.practicum.ewm.internal.client.EventsClient;
import ru.practicum.ewm.internal.client.UserClient;
import ru.practicum.ewm.request.dto.RequestDto;
import ru.practicum.ewm.request.mapper.RequestMapper;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.StatusRequest;
import ru.practicum.ewm.request.repository.RequestRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RequestServiceImpl implements RequestService {
    private final RequestRepository requestRepository;
    private final UserClient userClient;
    private final EventsClient eventsClient;
    private final StatsClient statsClient;

    @Override
    @Transactional
    public RequestDto addUserRequest(long userId, long eventId) {
        log.info("Save request");

        requireUser(userId);
        EventParticipationDto event = requireEvent(eventId);

        if (event.getInitiatorId().equals(userId)) {
            throw new ConflictException("Initiator cannot request participation in own event");
        }

        if (!event.getState().equals(EventState.PUBLISHED)) {
            throw new ConflictException("Cannot participate in unpublished event");
        }

        boolean exists = requestRepository.existsByRequesterIdAndEventId(userId, eventId);
        if (exists) {
            throw new ConflictException("Participation request already exists");
        }

        if (event.getParticipantLimit() > 0) {
            long confirmed = requestRepository.countByEventIdAndStatus(eventId, StatusRequest.CONFIRMED);
            if (confirmed >= event.getParticipantLimit()) {
                throw new ConflictException("Participant limit has been reached");
            }
        }

        StatusRequest statusRequest = (!event.getRequestModeration() || event.getParticipantLimit() == 0)
                ? StatusRequest.CONFIRMED
                : StatusRequest.PENDING;

        Request request = Request.builder()
                .requesterId(userId)
                .status(statusRequest)
                .created(LocalDateTime.now())
                .eventId(eventId)
                .build();

        Request savedRequest = requestRepository.save(request);
        sendRegister(userId, eventId);
        return RequestMapper.toRequestDto(savedRequest);
    }

    @Override
    @Transactional
    public RequestDto cancelRequest(long requesterId, long requestId) {
        Request request = requestRepository.findById(requestId).orElseThrow(
                () -> new NotFoundException(String.format("Request with id: %s was not found", requestId)));

        if (!request.getRequesterId().equals(requesterId)) {
            throw new NotFoundException(String.format("Requester with id: %s was not found", requesterId));
        }

        request.setStatus(StatusRequest.CANCELED);

        return RequestMapper.toRequestDto(requestRepository.save(request));
    }

    @Override
    public List<RequestDto> getUserRequests(long requesterId) {
        requireUser(requesterId);

        return requestRepository.findAllByRequesterId(requesterId).stream()
                .map(RequestMapper::toRequestDto)
                .toList();
    }

    @Override
    public List<RequestDto> getEventRequests(Long userId, Long eventId) {
        requireOwnedEvent(userId, eventId);

        return requestRepository.findAllByEventId(eventId).stream()
                .map(RequestMapper::toRequestDto)
                .toList();
    }

    @Override
    @Transactional
    public EventRequestStatusUpdateResult changeRequestStatus(Long userId,
                                                              Long eventId,
                                                              EventRequestStatusUpdateRequest request) {
        EventParticipationDto event = requireOwnedEvent(userId, eventId);

        if (isAutoConfirmationDisabled(event)) {
            return emptyResult();
        }

        List<Request> requests = requestRepository.findAllByIdInAndEventId(request.getRequestIds(), eventId);

        if (requests.size() != request.getRequestIds().size()) {
            throw new NotFoundException("One or more requests not found for event id=" + eventId);
        }

        validateRequests(requests);

        if (request.getStatus() == StatusRequest.CONFIRMED) {
            return processConfirmRequests(event, requests);
        } else {
            return processRejectRequests(requests);
        }
    }

    @Override
    public List<EventRequestCountDto> getConfirmedCounts(List<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return List.of();
        }
        return requestRepository.countByEventIdsAndStatus(eventIds, StatusRequest.CONFIRMED);
    }

    @Override
    public boolean hasConfirmedRequest(Long userId, Long eventId) {
        return requestRepository.existsByRequesterIdAndEventIdAndStatus(userId, eventId, StatusRequest.CONFIRMED);
    }

    private void sendRegister(long userId, long eventId) {
        try {
            statsClient.sendRegister(userId, eventId);
        } catch (Exception exception) {
            log.warn("Failed to send REGISTER action for user={} event={}: {}", userId, eventId, exception.getMessage());
        }
    }

    private void requireUser(long userId) {
        try {
            userClient.getUser(userId);
        } catch (FeignException.NotFound e) {
            throw new NotFoundException("User with id=" + userId + " was not found");
        } catch (FeignException e) {
            throw new ConflictException("User service is unavailable");
        }
    }

    private EventParticipationDto requireEvent(long eventId) {
        try {
            return eventsClient.getParticipation(eventId);
        } catch (FeignException.NotFound e) {
            throw new NotFoundException("Event with id=" + eventId + " was not found");
        } catch (FeignException e) {
            throw new ConflictException("Events service is unavailable");
        }
    }

    private EventParticipationDto requireOwnedEvent(Long userId, Long eventId) {
        EventParticipationDto event = requireEvent(eventId);
        if (!event.getInitiatorId().equals(userId)) {
            throw new NotFoundException(String.format("Event with id: %s was not found", eventId));
        }
        return event;
    }

    private boolean isAutoConfirmationDisabled(EventParticipationDto event) {
        return event.getParticipantLimit() == 0 || !event.getRequestModeration();
    }

    private EventRequestStatusUpdateResult emptyResult() {
        return new EventRequestStatusUpdateResult(List.of(), List.of());
    }

    private void validateRequests(List<Request> requests) {
        for (Request request : requests) {
            if (request.getStatus() != StatusRequest.PENDING) {
                throw new ConflictException("Request must have status PENDING");
            }
        }
    }

    private EventRequestStatusUpdateResult processConfirmRequests(EventParticipationDto event, List<Request> requests) {
        long confirmedCount = requestRepository.countByEventIdAndStatus(event.getId(), StatusRequest.CONFIRMED);
        int limit = event.getParticipantLimit();

        if (confirmedCount >= limit) {
            throw new ConflictException("The participant limit has been reached");
        }

        List<Request> confirmed = new ArrayList<>();
        List<Request> rejected = new ArrayList<>();

        for (Request request : requests) {
            if (confirmedCount >= limit) {
                throw new ConflictException("The participant limit has been reached");
            }
            request.setStatus(StatusRequest.CONFIRMED);
            confirmed.add(request);
            confirmedCount++;
        }

        rejectRemainingIfLimitReached(event, confirmedCount, rejected);

        return buildResult(confirmed, rejected);
    }

    private EventRequestStatusUpdateResult processRejectRequests(List<Request> requests) {
        List<Request> rejected = new ArrayList<>();

        for (Request request : requests) {
            request.setStatus(StatusRequest.REJECTED);
            rejected.add(request);
        }

        return buildResult(List.of(), rejected);
    }

    private void rejectRemainingIfLimitReached(EventParticipationDto event, long confirmedCount, List<Request> rejected) {
        if (confirmedCount < event.getParticipantLimit()) {
            return;
        }

        List<Request> pending = requestRepository.findAllByEventId(event.getId())
                .stream()
                .filter(request -> request.getStatus() == StatusRequest.PENDING)
                .toList();

        for (Request request : pending) {
            request.setStatus(StatusRequest.REJECTED);
            rejected.add(request);
        }
    }

    private EventRequestStatusUpdateResult buildResult(List<Request> confirmed, List<Request> rejected) {
        return new EventRequestStatusUpdateResult(
                confirmed.stream().map(RequestMapper::toRequestDto).toList(),
                rejected.stream().map(RequestMapper::toRequestDto).toList()
        );
    }
}
