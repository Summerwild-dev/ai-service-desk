package com.aidesk.aiservicedesk.websocket;

import com.aidesk.aiservicedesk.interceptor.WebSocketHandshakeInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class WebSocketHandler extends TextWebSocketHandler {
    @Autowired
    private WebSocketSessionManager sessions;


    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.register(session);
        sessions.sendMessage((Long) session.getAttributes().get(WebSocketHandshakeInterceptor.USER_ID),"ws已连接成功");
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.unregister(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        sessions.unregister(session);
        if (session.isOpen()) {
            session.close(CloseStatus.SERVER_ERROR);
        }
    }
}
