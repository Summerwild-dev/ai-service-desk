package com.aidesk.aiservicedesk.common;

public final class AiConversationContext {
    private static final ThreadLocal<Long> CONVERSATION_ID = new ThreadLocal<>();

    private AiConversationContext() {}

    public static void setConversationId(Long id) {
        CONVERSATION_ID.set(id);
    }

    public static Long getConversationId() {
        return CONVERSATION_ID.get();
    }

    public static void removeConversationId() {
        CONVERSATION_ID.remove();
    }
}
