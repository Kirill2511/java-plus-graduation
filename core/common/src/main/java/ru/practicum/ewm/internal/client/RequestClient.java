package ru.practicum.ewm.internal.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ru.practicum.ewm.internal.EventRequestCountDto;

import java.util.List;

@FeignClient(name = "request-service")
public interface RequestClient {

    @GetMapping("/internal/requests/counts")
    List<EventRequestCountDto> getConfirmedCounts(@RequestParam("eventIds") List<Long> eventIds);

    @GetMapping("/internal/requests/confirmed")
    Boolean hasConfirmedRequest(@RequestParam("userId") Long userId, @RequestParam("eventId") Long eventId);
}
