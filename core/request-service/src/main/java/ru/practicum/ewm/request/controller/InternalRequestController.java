package ru.practicum.ewm.request.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.practicum.ewm.internal.EventRequestCountDto;
import ru.practicum.ewm.request.service.RequestService;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/requests")
public class InternalRequestController {
    private final RequestService requestService;

    @GetMapping("/counts")
    public List<EventRequestCountDto> getConfirmedCounts(@RequestParam List<Long> eventIds) {
        return requestService.getConfirmedCounts(eventIds);
    }

    @GetMapping("/confirmed")
    public Boolean hasConfirmedRequest(@RequestParam Long userId, @RequestParam Long eventId) {
        return requestService.hasConfirmedRequest(userId, eventId);
    }
}
