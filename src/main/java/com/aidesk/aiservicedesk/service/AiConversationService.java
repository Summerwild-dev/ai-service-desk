package com.aidesk.aiservicedesk.service;

import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.vo.ChatVO;
import com.aidesk.aiservicedesk.entity.AiConversation;
import com.aidesk.aiservicedesk.entity.AiMessage;
import java.util.List;
import com.baomidou.mybatisplus.spring.service.IService;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

public interface AiConversationService extends IService<AiConversation> {
    Result<Long> createConversation();
    Result<ChatVO> chat(Long conversationId, String content);
    Flux<ServerSentEvent<Result<String>>> streamChat(Long conversationId, String content);
    Result<List<AiConversation>> listMine();
    Result<List<AiMessage>> messages(Long conversationId);
    Result<Void> deleteConversation(Long conversationId);
}
