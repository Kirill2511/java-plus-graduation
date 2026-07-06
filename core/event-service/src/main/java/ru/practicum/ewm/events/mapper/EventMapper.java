package ru.practicum.ewm.events.mapper;

import lombok.experimental.UtilityClass;
import ru.practicum.ewm.categories.dto.CategoryDto;
import ru.practicum.ewm.categories.model.Category;
import ru.practicum.ewm.error.BadRequestException;
import ru.practicum.ewm.events.dto.Location;
import ru.practicum.ewm.events.dto.EventFullDto;
import ru.practicum.ewm.events.dto.EventShortDto;
import ru.practicum.ewm.events.dto.NewEventDto;
import ru.practicum.ewm.events.dto.UpdateEventUserRequest;
import ru.practicum.ewm.events.model.EventState;
import ru.practicum.ewm.events.model.Event;
import ru.practicum.ewm.internal.EventParticipationDto;
import ru.practicum.ewm.user.dto.UserDto;
import ru.practicum.ewm.user.dto.UserShortDto;

import java.time.LocalDateTime;

@UtilityClass
public class EventMapper {

    public static Event toEvent(NewEventDto newEventDto, Category category, UserShortDto initiator) {
        Event event = new Event();
        event.setTitle(newEventDto.getTitle());
        event.setAnnotation(newEventDto.getAnnotation());
        event.setDescription(newEventDto.getDescription());
        event.setInitiatorId(initiator.getId());
        event.setCategory(category);
        event.setPaid(newEventDto.getPaid() != null ? newEventDto.getPaid() : false);
        event.setParticipantLimit(newEventDto.getParticipantLimit() != null ? newEventDto.getParticipantLimit() : 0);
        event.setRequestModeration(newEventDto.getRequestModeration() != null ? newEventDto.getRequestModeration() : true);
        event.setEventDate(newEventDto.getEventDate());
        event.setState(EventState.PENDING);
        event.setCreatedOn(LocalDateTime.now());
        event.setRating(0.0);
        if (newEventDto.getLocation() != null) {
            ru.practicum.ewm.events.model.Location loc = new ru.practicum.ewm.events.model.Location();
            loc.setLat(newEventDto.getLocation().getLat());
            loc.setLon(newEventDto.getLocation().getLon());
            event.setLocation(loc);
        }
        return event;
    }

    public static EventParticipationDto toEventParticipationDto(Event event) {
        return EventParticipationDto.builder()
                .id(event.getId())
                .initiatorId(event.getInitiatorId())
                .state(event.getState())
                .participantLimit(event.getParticipantLimit())
                .requestModeration(event.getRequestModeration())
                .build();
    }

    public static UserShortDto toUserShortDto(UserDto user) {
        UserShortDto dto = new UserShortDto();
        dto.setId(user.getId());
        dto.setName(user.getName());
        return dto;
    }

    public static EventShortDto toEventShortDto(Event event) {
        return toEventShortDto(event, userStub(event.getInitiatorId()), 0L, event.getRating());
    }

    public static EventShortDto toEventShortDto(Event event, UserShortDto initiator, long confirmedRequests) {
        return toEventShortDto(event, initiator, confirmedRequests, event.getRating());
    }

    public static EventShortDto toEventShortDto(Event event, UserShortDto initiator, long confirmedRequests, double rating) {
        EventShortDto dto = new EventShortDto();
        dto.setId(event.getId());
        dto.setTitle(event.getTitle());
        dto.setAnnotation(event.getAnnotation());
        if (event.getCategory() != null) {
            CategoryDto cat = new CategoryDto();
            cat.setId(event.getCategory().getId());
            cat.setName(event.getCategory().getName());
            dto.setCategory(cat);
        }
        dto.setPaid(event.getPaid());
        dto.setEventDate(event.getEventDate());
        dto.setConfirmedRequests((int) confirmedRequests);
        dto.setRating(rating);
        dto.setInitiator(initiator);
        return dto;
    }

    public static EventFullDto toEventFullDto(Event event) {
        return toEventFullDto(event, userStub(event.getInitiatorId()), 0L, event.getRating());
    }

    public static EventFullDto toEventFullDto(Event event, UserShortDto initiator, long confirmedRequests, double rating) {
        EventFullDto dto = new EventFullDto();
        dto.setId(event.getId());
        dto.setTitle(event.getTitle());
        dto.setAnnotation(event.getAnnotation());
        dto.setDescription(event.getDescription());
        if (event.getCategory() != null) {
            CategoryDto cat = new CategoryDto();
            cat.setId(event.getCategory().getId());
            cat.setName(event.getCategory().getName());
            dto.setCategory(cat);
        }
        dto.setPaid(event.getPaid());
        dto.setParticipantLimit(event.getParticipantLimit());
        dto.setRequestModeration(event.getRequestModeration());
        dto.setCreatedOn(event.getCreatedOn());
        dto.setEventDate(event.getEventDate());
        dto.setPublishedOn(event.getPublishedOn());
        dto.setState(event.getState());
        dto.setConfirmedRequests((int) confirmedRequests);
        dto.setRating(rating);
        dto.setInitiator(initiator);
        if (event.getLocation() != null) {
            Location loc = new Location();
            loc.setLat(event.getLocation().getLat());
            loc.setLon(event.getLocation().getLon());
            dto.setLocation(loc);
        }
        return dto;
    }

    public static void updateEventFromDto(UpdateEventUserRequest request, Event event) {
        if (request.getTitle() != null) event.setTitle(request.getTitle());
        if (request.getAnnotation() != null) event.setAnnotation(request.getAnnotation());
        if (request.getDescription() != null) event.setDescription(request.getDescription());
        if (request.getPaid() != null) event.setPaid(request.getPaid());
        if (request.getEventDate() != null) event.setEventDate(request.getEventDate());
        if (request.getParticipantLimit() != null) event.setParticipantLimit(request.getParticipantLimit());
        if (request.getRequestModeration() != null) event.setRequestModeration(request.getRequestModeration());
        if (request.getStateAction() != null) {
            switch (request.getStateAction()) {
                case SEND_TO_REVIEW -> event.setState(EventState.PENDING);
                case CANCEL_REVIEW -> event.setState(EventState.CANCELED);
                case PUBLISH_EVENT, REJECT_EVENT -> throw new BadRequestException(
                        "State action '" + request.getStateAction() + "' is not allowed for user requests");
            }
        }
    }

    private static UserShortDto userStub(Long userId) {
        UserShortDto initiator = new UserShortDto();
        initiator.setId(userId);
        initiator.setName("");
        return initiator;
    }
}
