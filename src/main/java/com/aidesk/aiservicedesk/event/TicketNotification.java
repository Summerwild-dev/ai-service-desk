package com.aidesk.aiservicedesk.event;

import com.aidesk.aiservicedesk.dto.WebSocketMessage;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public record TicketNotification(WebSocketMessage<?> message, Set<Long> recipients) {
    public static TicketNotification to(String type, String ticketNo, Object data, Long... recipients) {
        return new TicketNotification(new WebSocketMessage<>(type, ticketNo, data),
                Arrays.stream(recipients).filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet())
        );
    }
}
