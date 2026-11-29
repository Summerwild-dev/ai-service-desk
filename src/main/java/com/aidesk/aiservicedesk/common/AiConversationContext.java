package com.aidesk.aiservicedesk.common;

public final class AiConversationContext {
    private static final ThreadLocal<Long> CONVERSATION_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> TICKET_NO = new ThreadLocal<>();

    public static String getTicketNo() {
        return TICKET_NO.get();
    }

    public static void setTicketNo(String ticketNo) {
        TICKET_NO.set(ticketNo);
    }

    private AiConversationContext() {}

    public static void setConversationId(Long id) {
        CONVERSATION_ID.set(id);
    }

    public static Long getConversationId() {
        return CONVERSATION_ID.get();
    }

    public static void removeConversationId() {
        CONVERSATION_ID.remove();
        TICKET_NO.remove();
    }
}
