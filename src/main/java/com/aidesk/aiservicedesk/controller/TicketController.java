package com.aidesk.aiservicedesk.controller;

import com.aidesk.aiservicedesk.common.PageResult;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketDTO;
import com.aidesk.aiservicedesk.dto.TicketQueryDTO;
import com.aidesk.aiservicedesk.vo.TicketDetailVO;
import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.service.TicketService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ticket")
public class TicketController {
    @Autowired
    private TicketService ticketService;

    /**
     * 管理员手动分配
     * @param ticketNo
     * @param assigneeId
     * @return
     */
    @PutMapping("/{ticketNo}/assign")
    public Result<Void> assign(@PathVariable String ticketNo, @RequestParam Long assigneeId) {
        return ticketService.assign(ticketNo, assigneeId);
    }

    /**
     * 创建工单
     * @param ticketDTO
     * @return
     */
    @PostMapping
    public Result<String> create(@RequestBody TicketDTO ticketDTO) {
        return ticketService.createTicket(ticketDTO);
    }

    /**
     * 查询工单
     * @param query
     * @return
     */
    @GetMapping("/list")
    public Result<PageResult<Ticket>> list(TicketQueryDTO query) {
        return ticketService.listTickets(query);
    }

    /**
     * 查询工单详情
     * @param ticketNo
     * @return
     */
    @GetMapping("/{ticketNo}")
    public Result<TicketDetailVO> detail(@PathVariable String ticketNo) {
        return ticketService.detail(ticketNo);
    }
}
