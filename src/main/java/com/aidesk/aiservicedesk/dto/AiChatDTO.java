package com.aidesk.aiservicedesk.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AiChatDTO {
    @NotBlank(message = "消息内容不能为空")
    private String content;
}
