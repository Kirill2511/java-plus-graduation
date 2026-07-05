package ru.practicum.ewm.internal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import ru.practicum.ewm.events.model.EventState;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventParticipationDto {
    private Long id;
    private Long initiatorId;
    private EventState state;
    private Integer participantLimit;
    private Boolean requestModeration;
}
