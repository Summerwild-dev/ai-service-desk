package com.aidesk.aiservicedesk.vo;

import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.entity.TicketRecord;
import java.util.List;
import lombok.Data;

@Data
public class TicketDetailVO {
    /** 工单详情。 */
    private Ticket ticket;

    /** 工单历史记录。 */
    private List<TicketRecord> records;
}
