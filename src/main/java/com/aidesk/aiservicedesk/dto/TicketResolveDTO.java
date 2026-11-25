package com.aidesk.aiservicedesk.dto;

import lombok.Data;

/**
 * 客服提交处理结果
 */
@Data
public class TicketResolveDTO {
    /** 处理结果。 */
    private String content;
}
