package com.aidesk.aiservicedesk.ai.tool;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.AiConversationContext;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketDTO;
import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.enums.OperatorType;
import com.aidesk.aiservicedesk.service.TicketService;
import com.aidesk.aiservicedesk.vo.TicketDetailVO;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class HumanSupportTool {
    @Autowired
    private TicketService ticketService;

    @Tool(description = "转接人工客服，会真实提交一次人工服务请求。仅当用户在当前请求中明确要求转人工、找客服处理，"
            + "或尝试方案仍未解决并明确要求人工处理时调用，同一请求只提交一次。"
            + "普通咨询、描述问题、抱怨、着急、不满意或问题复杂都不足以触发转接。"
            + "未了解具体问题时先询问。"
            + "根据工具返回的真实结果处理："
            + "PENDING 表示等待客服接入，告知用户正在等待客服，用户仍可继续与 AI 交流；"
            + "PROCESSING 表示人工客服已正式接管，请正常生成简短的转接确认回复，无需继续解答原问题；"
            + "若工具执行失败，根据实际失败原因回复用户，不得声称转接成功。")
    public Result<TransferResult> transferToHuman(
            @ToolParam(description = "根据当前问题整理的简洁标题，最多 200 字。") String title,
            @ToolParam(description = "给人工客服的问题摘要：用户遇到的问题、已尝试的办法、仍存在的问题及必要上下文。"
                    + "仅使用对话中已知的信息，不复制整段聊天记录。") String content,
            @ToolParam(description = "问题分类：ACCOUNT（账号）、TECHNICAL（技术）、FUNCTION（功能）、OTHER（其他）。") String category) {
        if (BaseContext.getCurrentId() == null || !OperatorType.USER.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("仅登录的普通用户可转接人工客服");
        }
        TicketDTO request = new TicketDTO();
        request.setTitle(title);
        request.setContent(content);
        request.setCategory(category);
        Long conversationId = AiConversationContext.getConversationId();
        if (conversationId == null) {
            return Result.failure("无法获取当前会话");
        }
        String ticketNo = AiConversationContext.getTicketNo();
        if (ticketNo == null) {
            Result<String> created = ticketService.createTicket(request, conversationId);
            if (created.getCode() == 0) {
                return Result.failure(created.getMessage());
            }
            ticketNo = created.getData();
            AiConversationContext.setTicketNo(ticketNo);
        }
        Result<TicketDetailVO> detail = ticketService.detail(ticketNo);
        if (detail.getCode() == 0) {
            return Result.failure("您的工单创建成功!订单号："+ticketNo+"当前服务器异常"+"请勿重复提交");
        }
        Ticket ticket = detail.getData().getTicket();
        return Result.success(new TransferResult(ticketNo, ticket.getStatus()));
    }

    public record TransferResult(String ticketNo, String status) {}
}
