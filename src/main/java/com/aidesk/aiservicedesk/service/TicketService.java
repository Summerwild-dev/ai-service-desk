package com.aidesk.aiservicedesk.service;

import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.common.PageResult;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketDTO;
import com.aidesk.aiservicedesk.dto.TicketReplyDTO;
import com.aidesk.aiservicedesk.dto.TicketResolveDTO;
import com.aidesk.aiservicedesk.dto.TicketRejectDTO;
import com.aidesk.aiservicedesk.dto.TicketQueryDTO;
import com.aidesk.aiservicedesk.vo.TicketDetailVO;
import com.baomidou.mybatisplus.spring.service.IService;

public interface TicketService extends IService<Ticket> {

    Result<Void> reply(String ticketNo, TicketReplyDTO replyDTO);

    Result<Void> resolve(String ticketNo, TicketResolveDTO resolveDTO);

    Result<Void> confirm(String ticketNo);

    Result<Void> reject(String ticketNo, TicketRejectDTO rejectDTO);
    Result<String> createTicket(TicketDTO ticketDTO);
    Result<String> createTicket(TicketDTO ticketDTO, Long sourceConversationId);
    Result<PageResult<Ticket>> listTickets(TicketQueryDTO query);
    Result<TicketDetailVO> detail(String ticketNo);
    Result<Void> assign(String ticketNo, Long assigneeId);

    Result<Void> cancel(String ticketNo);

    Result<Void> updatePriority(String ticketNo, String priority);
}
