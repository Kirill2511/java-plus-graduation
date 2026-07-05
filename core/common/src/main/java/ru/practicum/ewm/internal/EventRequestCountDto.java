package ru.practicum.ewm.internal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventRequestCountDto {
    private Long eventId;
    private Long confirmedRequests;
}
