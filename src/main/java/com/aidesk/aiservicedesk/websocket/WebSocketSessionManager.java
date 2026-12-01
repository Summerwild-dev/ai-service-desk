package com.aidesk.aiservicedesk.websocket;

import com.aidesk.aiservicedesk.interceptor.WebSocketHandshakeInterceptor;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

@Slf4j
@Component
public class WebSocketSessionManager {
    private static final int SEND_TIME_LIMIT_MS = 10_000;
    private static final int BUFFER_LIMIT_BYTES = 64 * 1024;
    private final ConcurrentHashMap<Long, WebSocketSession> sessions = new ConcurrentHashMap<>();

    void register(WebSocketSession session) {
        Long userId = (Long) session.getAttributes().get(WebSocketHandshakeInterceptor.USER_ID);
        WebSocketSession current = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
        WebSocketSession previous = sessions.put(userId, current);
        if (previous != null) {
            close(previous, CloseStatus.NORMAL);
        }
        if (!session.isOpen()) {
            sessions.remove(userId, current);
        }
    }

    void unregister(WebSocketSession session) {
        Long userId = (Long) session.getAttributes().get(WebSocketHandshakeInterceptor.USER_ID);
        // 回调拿到的是原始 session，按连接 ID 核对，避免旧连接误删新连接。
        sessions.computeIfPresent(userId, (id, current) ->
                current.getId().equals(session.getId()) ? null : current);
    }
    //向客户端发送消息
    public void sendMessage(Long userId, String message) {
        WebSocketSession session = sessions.get(userId);
        if (session == null) {
            return;
        }
        try {
            if (session.isOpen()) {
                session.sendMessage(new TextMessage(message));
            } else {
                sessions.remove(userId, session);
            }
        } catch (IOException | RuntimeException ex) {
            sessions.remove(userId, session);
            log.warn("WebSocket 推送失败，用户 ID：{}", userId);
            close(session, CloseStatus.SERVER_ERROR);
        }
    }

    //关闭连接
    private void close(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException | RuntimeException ex) {
            log.warn("WebSocket 关闭失败，连接 ID：{}", session.getId());
        }
    }
}
