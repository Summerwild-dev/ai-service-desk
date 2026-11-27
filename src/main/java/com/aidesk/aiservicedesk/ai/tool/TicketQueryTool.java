package com.aidesk.aiservicedesk.ai.tool;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.enums.OperatorType;
import com.aidesk.aiservicedesk.service.TicketService;
import com.aidesk.aiservicedesk.vo.TicketDetailVO;
import java.time.LocalDateTime;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class TicketQueryTool {
    @Autowired
    private TicketService ticketService;

    @Tool(description = "按工单编号 ticketNo 查询当前登录用户自己提交的指定工单。"
            + "当用户询问该工单的状态、处理情况、优先级或负责人时使用。缺少编号时请询问用户。")
    public Result<TicketSummary> queryTicket(
            @ToolParam(description = "用户提供的工单业务编号，格式为 TK 加数字。") String ticketNo) {
        if (BaseContext.getCurrentId() == null || !OperatorType.USER.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("仅登录用户可查询自己的工单");
        }
        Result<TicketDetailVO> detail = ticketService.detail(ticketNo);
        if (detail.getCode() == 0) {
            // 对模型统一返回查询失败，避免通过错误原因推断其他用户的工单是否存在。
            return Result.failure("未找到当前账号可查看的工单，请核对工单编号");
        }
        Ticket ticket = detail.getData().getTicket();
        return Result.success(new TicketSummary(ticket.getTicketNo(), ticket.getTitle(), ticket.getCategory(),
                ticket.getPriority(), ticket.getStatus(), ticket.getAssigneeNickname(),
                ticket.getCreateTime(), ticket.getUpdateTime(), ticket.getFinishTime()));
    }

    public record TicketSummary(String ticketNo, String title, String category, String priority,
                                String status, String assigneeNickname, LocalDateTime createTime,
                                LocalDateTime updateTime, LocalDateTime finishTime) {}
}
