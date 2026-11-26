package com.aidesk.aiservicedesk.controller;

import com.aidesk.aiservicedesk.common.PageResult;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketDTO;
import com.aidesk.aiservicedesk.dto.TicketReplyDTO;
import com.aidesk.aiservicedesk.dto.TicketResolveDTO;
import com.aidesk.aiservicedesk.dto.TicketRejectDTO;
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

    @PutMapping("/{ticketNo}/cancel")
    public Result<Void> cancel(@PathVariable String ticketNo) {
        return ticketService.cancel(ticketNo);
    }

    @PutMapping("/{ticketNo}/priority")
    public Result<Void> updatePriority(@PathVariable String ticketNo, @RequestParam(required = false) String priority) {
        return ticketService.updatePriority(ticketNo, priority);
    }

    /**
     *
     * @param ticketNo
     * @param replyDTO
     * @return
     */
    @PostMapping("/{ticketNo}/reply")
    public Result<Void> reply(@PathVariable String ticketNo, @RequestBody TicketReplyDTO replyDTO) {
        return ticketService.reply(ticketNo, replyDTO);
    }

    @PutMapping("/{ticketNo}/resolve")
    public Result<Void> resolve(@PathVariable String ticketNo, @RequestBody TicketResolveDTO resolveDTO) {
        return ticketService.resolve(ticketNo, resolveDTO);
    }

    @PutMapping("/{ticketNo}/confirm")
    public Result<Void> confirm(@PathVariable String ticketNo) {
        return ticketService.confirm(ticketNo);
    }

    @PutMapping("/{ticketNo}/reject")
    public Result<Void> reject(@PathVariable String ticketNo, @RequestBody TicketRejectDTO rejectDTO) {
        return ticketService.reject(ticketNo, rejectDTO);
    }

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
