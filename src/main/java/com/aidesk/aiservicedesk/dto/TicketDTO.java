package com.aidesk.aiservicedesk.dto;

import lombok.Data;

@Data
public class TicketDTO {
    /** 工单标题。 */
    private String title;

    /** 工单操作内容。 */
    private String content;

    /** 工单分类。 */
    private String category;

    /** 工单优先级。 */
    private String priority;

    /** 处理人 ID。 */
    private Long assigneeId;

    /** 是否确认。 */
    private Boolean confirmed;
}
