package com.aidesk.aiservicedesk.websocket;

import com.aidesk.aiservicedesk.event.TicketNotification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;


@Component//交给spring管理
@Slf4j
@RequiredArgsConstructor
public class TicketNotificationListener {
    private final ObjectMapper objectMapper;
    private final WebSocketSessionManager sessions;

    // 默认 AFTER_COMMIT，事务回滚时不会发送。
    @TransactionalEventListener
    public void afterCommit(TicketNotification event) {
        try {
            String json = objectMapper.writeValueAsString(event.message());
            for (Long userId : event.recipients()) {
                sessions.sendMessage(userId, json);
            }
        } catch (RuntimeException ex) {
            log.warn("工单通知发送失败，编号：{}，类型：{}", event.message().ticketNo(), event.message().type());
        }
    }
}
