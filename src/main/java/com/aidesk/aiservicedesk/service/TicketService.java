package com.aidesk.aiservicedesk.service;

import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.common.PageResult;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketDTO;
import com.aidesk.aiservicedesk.dto.TicketQueryDTO;
import com.aidesk.aiservicedesk.vo.TicketDetailVO;
import com.baomidou.mybatisplus.spring.service.IService;

public interface TicketService extends IService<Ticket> {
    Result<String> createTicket(TicketDTO ticketDTO);
    Result<PageResult<Ticket>> listTickets(TicketQueryDTO query);
    Result<TicketDetailVO> detail(String ticketNo);
    Result<Void> assign(String ticketNo, Long assigneeId);
}
