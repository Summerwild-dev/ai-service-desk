package com.aidesk.aiservicedesk.ai.tool;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.PageResult;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketQueryDTO;
import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.enums.OperatorType;
import com.aidesk.aiservicedesk.service.TicketService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class MyTicketsTool {
    @Autowired
    private TicketService ticketService;

    @Tool(description = "查询当前登录用户自己提交的工单列表，最近提交的排在最前，每页 10 条。"
            + "查询全部或最近提交的工单可省略状态。明确只查“处理中”时使用 PROCESSING。"
            + "询问尚未结束、没处理完、当前有效或当前仍在处理的所有问题时，使用 ACTIVE 一次查询所需页。")
    public Result<TicketList> queryMyTickets(
            @ToolParam(required = false, description = "ACTIVE 合并查询待处理、处理中、待确认。单状态可选 "
                    + "PENDING、PROCESSING、WAITING_CONFIRMATION、COMPLETED、CLOSED。省略表示不限状态。")
            String status,
            @ToolParam(required = false, description = "页码，从 1 开始，默认第一页。") Integer page) {
        if (BaseContext.getCurrentId() == null || !OperatorType.USER.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("仅登录用户可查询自己的工单");
        }
        TicketQueryDTO query = new TicketQueryDTO();
        query.setStatus(status);
        if (page != null) {
            query.setPage(page);
        }
        Result<PageResult<Ticket>> result = ticketService.listTickets(query);
        if (result.getCode() == 0) {
            return Result.failure(result.getMessage());
        }
        PageResult<Ticket> data = result.getData();
        List<TicketItem> tickets = data.getRecords().stream().map(ticket -> new TicketItem(
                ticket.getTicketNo(), ticket.getTitle(), ticket.getCategory(), ticket.getPriority(),
                ticket.getStatus(), ticket.getAssigneeNickname(), ticket.getCreateTime(), ticket.getFinishTime()))
                .toList();
        return Result.success(new TicketList(data.getTotal(), query.getPage(), tickets));
    }

    public record TicketList(long total, int page, List<TicketItem> tickets) {}

    public record TicketItem(String ticketNo, String title, String category, String priority, String status,
                             String assigneeNickname, LocalDateTime createTime, LocalDateTime finishTime) {}
}
