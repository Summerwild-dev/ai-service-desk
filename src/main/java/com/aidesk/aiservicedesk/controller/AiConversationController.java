package com.aidesk.aiservicedesk.controller;

import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.AiChatDTO;
import jakarta.validation.Valid;
import com.aidesk.aiservicedesk.entity.AiConversation;
import com.aidesk.aiservicedesk.entity.AiMessage;
import java.util.List;
import com.aidesk.aiservicedesk.service.AiConversationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai/conversation")
public class AiConversationController {
    @Autowired
    private AiConversationService conversationService;

    @PostMapping
    public Result<Long> create() {
        return conversationService.createConversation();
    }

    @GetMapping("/list")
    public Result<List<AiConversation>> list() {
        return conversationService.listMine();
    }

    /**
     * ai开启会话
     * @param conversationId
     * @param chatDto
     * @return
     */
    @PostMapping("/{conversationId}/chat")
    public Result<String> chat(@PathVariable Long conversationId, @Valid @RequestBody AiChatDTO chatDto) {
        return conversationService.chat(conversationId, chatDto.getContent());
    }

    @GetMapping("/{conversationId}/messages")
    public Result<List<AiMessage>> messages(@PathVariable Long conversationId) {
        return conversationService.messages(conversationId);
    }

    @DeleteMapping("/{conversationId}")
    public Result<Void> delete(@PathVariable Long conversationId) {
        return conversationService.deleteConversation(conversationId);
    }
}
