package com.aidesk.aiservicedesk.dto;

public record WebSocketMessage<T>(String type, String ticketNo, T data) {

    public record Assignment(Long assigneeId, String assigneeNickname, String status) {

    }
}
