package com.aidesk.aiservicedesk.dto;

import lombok.Data;

@Data
public class TicketQueryDTO {
    /** 当前页码，从 1 开始。 */
    private Integer page = 1;

    /** 每页记录数。 */
    private Integer pageSize = 10;

    /** 工单编号。 */
    private String ticketNo;

    /** 工单标题。 */
    private String title;

    /** 工单状态。 */
    private String status;

    /** 工单分类。 */
    private String category;

    /** 工单优先级。 */
    private String priority;
}
