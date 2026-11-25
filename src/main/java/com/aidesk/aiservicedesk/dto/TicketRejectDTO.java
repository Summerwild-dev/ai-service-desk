package com.aidesk.aiservicedesk.dto;

import lombok.Data;

/**
 * 用户提交退回原因
 */
@Data
public class TicketRejectDTO {
    /** 退回原因。 */
    private String content;
}
