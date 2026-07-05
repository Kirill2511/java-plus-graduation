package ru.practicum.ewm.internal.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import ru.practicum.ewm.events.dto.EventShortDto;
import ru.practicum.ewm.internal.EventParticipationDto;

import java.util.List;

@FeignClient(name = "event-service")
public interface EventsClient {

    @GetMapping("/internal/events/{eventId}/participation")
    EventParticipationDto getParticipation(@PathVariable Long eventId);

    @GetMapping("/internal/events/{eventId}/short")
    EventShortDto getEventShort(@PathVariable Long eventId);

    @GetMapping("/internal/events/short")
    List<EventShortDto> getEventsShort(@RequestParam("ids") List<Long> ids);
}
