package com.aidesk.aiservicedesk.service.impl;

import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.dto.WebSocketMessage;
import com.aidesk.aiservicedesk.event.TicketNotification;
import org.springframework.context.ApplicationEventPublisher;
import com.aidesk.aiservicedesk.entity.AiConversation;
import com.aidesk.aiservicedesk.enums.AiConversationStatus;
import com.aidesk.aiservicedesk.mapper.AiConversationMapper;
import com.aidesk.aiservicedesk.common.PageResult;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.TicketDTO;
import com.aidesk.aiservicedesk.dto.TicketReplyDTO;
import com.aidesk.aiservicedesk.dto.TicketResolveDTO;
import com.aidesk.aiservicedesk.dto.TicketRejectDTO;
import java.time.LocalDateTime;
import com.aidesk.aiservicedesk.dto.TicketQueryDTO;
import com.aidesk.aiservicedesk.vo.TicketDetailVO;
import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.RedisIdWorker;
import com.aidesk.aiservicedesk.entity.TicketRecord;
import com.aidesk.aiservicedesk.entity.SysUser;
import com.aidesk.aiservicedesk.mapper.SysUserMapper;
import com.aidesk.aiservicedesk.service.TicketRecordService;
import com.aidesk.aiservicedesk.enums.OperatorType;
import com.aidesk.aiservicedesk.enums.TicketCategory;
import com.aidesk.aiservicedesk.enums.TicketPriority;
import com.aidesk.aiservicedesk.enums.TicketStatus;
import com.aidesk.aiservicedesk.enums.TicketRecordType;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import com.aidesk.aiservicedesk.mapper.TicketMapper;
import com.aidesk.aiservicedesk.service.TicketService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

@Service
public class TicketServiceImpl extends ServiceImpl<TicketMapper, Ticket> implements TicketService {
    /** 工单编号格式：TK 前缀加最多 19 位数字。 */
    private static final Pattern TICKET_NO = Pattern.compile("TK\\d{1,19}");
    @Autowired
    private RedisIdWorker idWorker;
    @Autowired
    private TicketRecordService history;
    @Autowired
    private SysUserMapper users;
    @Autowired
    private AiConversationMapper conversations;
    @Autowired
    //spring集成的事件发布机制，要发送某类型事件，会先去找事件监听器
    private ApplicationEventPublisher events;

    /**
     * 用户/客服回复
     * @param ticketNo
     * @param replyDTO
     * @return
     */
    @Override
    @Transactional
    public Result<Void> reply(String ticketNo, TicketReplyDTO replyDTO) {
        Ticket ticket = lockTicket(ticketNo);
        String error = processingError(ticket, TicketStatus.PROCESSING, "回复", OperatorType.USER, OperatorType.SUPPORT);
        if (error != null) {
            return Result.failure(error);
        }
        String content = replyDTO.getContent();
        if (!StringUtils.hasText(content)) {
            return Result.failure("回复内容不能为空");
        }
        TicketRecord record = processingRecord(ticket, TicketRecordType.REPLY, content);
        history.save(record);
        Long recipient = OperatorType.USER.name().equals(record.getOperatorType())
                ? ticket.getAssigneeId() : ticket.getUserId();
        // 回读数据库生成的消息时间，与历史记录保持一致。
        events.publishEvent(TicketNotification.to("TICKET_REPLY", ticketNo, history.getById(record.getId()), recipient));
        return Result.success();
    }

    /**
     * 客服提交处理结果
     * @param ticketNo
     * @param resolveDTO
     * @return
     */
    @Override
    @Transactional
    public Result<Void> resolve(String ticketNo, TicketResolveDTO resolveDTO) {
        Ticket ticket = lockTicket(ticketNo);
        String error = processingError(ticket, TicketStatus.PROCESSING, "提交处理结果", OperatorType.SUPPORT);
        if (error != null) {
            return Result.failure(error);
        }
        String content = resolveDTO.getContent();
        if (!StringUtils.hasText(content)) {
            return Result.failure("处理结果不能为空");
        }
        changeStatus(ticket, TicketStatus.WAITING_CONFIRMATION, content);
        return Result.success();
    }

    /**
     * 用户确认
     * @param ticketNo
     * @return
     */
    @Override
    @Transactional
    public Result<Void> confirm(String ticketNo) {
        Ticket ticket = lockTicket(ticketNo);
        String error = processingError(ticket, TicketStatus.WAITING_CONFIRMATION, "确认", OperatorType.USER);
        if (error != null) {
            return Result.failure(error);
        }
        changeStatus(ticket, TicketStatus.COMPLETED, "用户确认问题已解决");
        return Result.success();
    }

    /**
     * 用户退回
     * @param ticketNo
     * @param rejectDTO
     * @return
     */
    @Override
    @Transactional
    public Result<Void> reject(String ticketNo, TicketRejectDTO rejectDTO) {
        Ticket ticket = lockTicket(ticketNo);
        String error = processingError(ticket, TicketStatus.WAITING_CONFIRMATION, "退回", OperatorType.USER);
        if (error != null) {
            return Result.failure(error);
        }
        String content = rejectDTO.getContent();
        if (!StringUtils.hasText(content)) {
            return Result.failure("退回原因不能为空");
        }
        changeStatus(ticket, TicketStatus.PROCESSING, content);
        return Result.success();
    }

    /**
     * 锁住记录，防止换行执行
     * @param ticketNo
     * @return
     */
    private Ticket lockTicket(String ticketNo) {
        return baseMapper.selectList(Wrappers.<Ticket>lambdaQuery()
                .eq(Ticket::getTicketNo, ticketNo).last("FOR UPDATE")).stream().findFirst().orElse(null);
    }

    /**
     * 工单处理需要校验的一些状态，权限，当前登录用户只能处理自己的订单
     * @param ticket
     * @param expected
     * @param action
     * @param allowed
     * @return
     */
    private String processingError(Ticket ticket, TicketStatus expected, String action, OperatorType... allowed) {
        if (ticket == null) {
            return "工单不存在";
        }
        Long id = BaseContext.getCurrentId();
        String role = BaseContext.getCurrentRole();
        if (id == null || Arrays.stream(allowed).noneMatch(type -> type.name().equals(role))) {
            return "无权限执行该操作";
        }
        Long participant = OperatorType.USER.name().equals(role) ? ticket.getUserId() : ticket.getAssigneeId();
        if (!id.equals(participant)) {
            return "无权操作该工单";
        }
        return expected.name().equals(ticket.getStatus()) ? null : "当前工单状态不支持" + action;
    }

    /**
     * 工单处理产生的记录
     * @param ticket
     * @param type
     * @param content
     * @return
     */
    private TicketRecord processingRecord(Ticket ticket, TicketRecordType type, String content) {
        TicketRecord record = new TicketRecord();
        record.setTicketId(ticket.getId());
        record.setOperatorId(BaseContext.getCurrentId());
        record.setOperatorType(BaseContext.getCurrentRole());
        record.setRecordType(type.name());
        record.setContent(content);
        return record;
    }

    /**
     * 用户在pending和processing取消工单
     * @param ticketNo
     * @return
     */
    @Override
    @Transactional
    public Result<Void> cancel(String ticketNo) {
        Long userId = BaseContext.getCurrentId();
        if (userId == null || !OperatorType.USER.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("无权限执行该操作");
        }
        Ticket ticket = lockTicket(ticketNo);
        if (ticket == null) {
            return Result.failure("工单不存在");
        }
        if (!userId.equals(ticket.getUserId())) {
            return Result.failure("无权操作该工单");
        }
        String oldStatus = ticket.getStatus();
        if (!TicketStatus.PENDING.name().equals(oldStatus) && !TicketStatus.PROCESSING.name().equals(oldStatus)) {
            return Result.failure("当前工单状态不支持取消");
        }
        String closed = TicketStatus.CLOSED.name();
        lambdaUpdate().eq(Ticket::getId, ticket.getId())
                .set(Ticket::getStatus, closed).set(Ticket::getFinishTime, LocalDateTime.now()).update();
        TicketRecord record = processingRecord(ticket, TicketRecordType.CLOSE, "用户取消工单");
        record.setOldStatus(oldStatus);
        record.setNewStatus(closed);
        history.save(record);
        events.publishEvent(TicketNotification.to("TICKET_STATUS_CHANGED", ticket.getTicketNo(),
                Map.of("status", closed), ticket.getUserId(), ticket.getAssigneeId()));
        return Result.success();
    }

    /**
     * 管理员修改优先级
     * @param ticketNo
     * @param priority
     * @return
     */
    @Override
    @Transactional
    public Result<Void> updatePriority(String ticketNo, String priority) {
        if (BaseContext.getCurrentId() == null || !OperatorType.ADMIN.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("无权限执行该操作");
        }
        Ticket ticket = lockTicket(ticketNo);
        if (ticket == null) {
            return Result.failure("工单不存在");
        }
        if (Arrays.stream(TicketPriority.values()).noneMatch(value -> value.name().equals(priority))) {
            return Result.failure("工单优先级不合法");
        }
        String status = ticket.getStatus();
        if (!TicketStatus.PENDING.name().equals(status) && !TicketStatus.PROCESSING.name().equals(status)
                && !TicketStatus.WAITING_CONFIRMATION.name().equals(status)) {
            return Result.failure("当前工单状态不支持修改优先级");
        }
        if (priority.equals(ticket.getPriority())) {
            return Result.failure("工单已经是该优先级");
        }
        lambdaUpdate().eq(Ticket::getId, ticket.getId()).set(Ticket::getPriority, priority).update();
        String content = "管理员修改工单优先级：" + ticket.getPriority() + " → " + priority;
        history.save(processingRecord(ticket, TicketRecordType.PRIORITY_CHANGE, content));
        return Result.success();
    }

    /**
     * 更改工单状态（同时提交工单记录）
     * @param ticket
     * @param next
     * @param content
     */
    private void changeStatus(Ticket ticket, TicketStatus next, String content) {
        //update是参数
        var update = lambdaUpdate().eq(Ticket::getId, ticket.getId()).set(Ticket::getStatus, next.name());
        //如果已经完成，可以直接设定完成时间
        if (next == TicketStatus.COMPLETED) {
            update.set(Ticket::getFinishTime, LocalDateTime.now());
        }
        // update（）执行方法
        update.update();
        TicketRecord record = processingRecord(ticket, TicketRecordType.STATUS_CHANGE, content);
        record.setOldStatus(ticket.getStatus());
        record.setNewStatus(next.name());
        history.save(record);
        events.publishEvent(TicketNotification.to("TICKET_STATUS_CHANGED", ticket.getTicketNo(),
                Map.of("status", next.name()), ticket.getUserId(), ticket.getAssigneeId()));
    }

    /**
     * 人工创建工单
     * @param ticketDTO
     * @return
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result<String> createTicket(TicketDTO ticketDTO) {
        return createTicket(ticketDTO, null);
    }

    /**
     * ai转接创建工单
     * @param ticketDTO
     * @param sourceConversationId
     * @return
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result<String> createTicket(TicketDTO ticketDTO, Long sourceConversationId) {
        Long userId = BaseContext.getCurrentId();
        if (userId == null || !OperatorType.USER.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("仅普通用户可创建工单，请确认登录身份");
        }
        String title = ticketDTO.getTitle();
        if (!StringUtils.hasText(title) || title.codePointCount(0, title.length()) > 200) {
            return Result.failure("标题须为 1 至 200 个字符");
        }
        if (!StringUtils.hasText(ticketDTO.getContent())) {
            return Result.failure("问题描述不能为空");
        }
        if (Arrays.stream(TicketCategory.values()).noneMatch(c -> c.name().equals(ticketDTO.getCategory()))) {
            return Result.failure("工单分类无效");
        }
        if (ticketDTO.getPriority() != null || ticketDTO.getAssigneeId() != null) {
            return Result.failure("创建工单时不能指定优先级或客服");
        }
        if (sourceConversationId != null) {
            // 与删除、其他转接串行，避免模型等待期间会话已被删除或转接。
            var owned = conversations.selectList(Wrappers.<AiConversation>lambdaQuery()
                    .eq(AiConversation::getId, sourceConversationId).eq(AiConversation::getUserId, userId)
                    .last("FOR UPDATE"));
            if (owned.isEmpty()) {
                return Result.failure("会话不存在或无权访问");
            }
            if (!AiConversationStatus.ACTIVE.name().equals(owned.get(0).getStatus())) {
                return Result.failure("当前会话已转接人工客服，请等待人工客服处理");
            }
        }
        Ticket ticket = new Ticket();
        ticket.setSourceConversationId(sourceConversationId);
        ticket.setTicketNo("TK" + idWorker.nextId("ticket"));
        ticket.setUserId(userId);
        ticket.setTitle(title);
        ticket.setContent(ticketDTO.getContent());
        ticket.setCategory(ticketDTO.getCategory());
        ticket.setPriority(TicketPriority.NORMAL.name());
        ticket.setStatus(TicketStatus.PENDING.name());
        save(ticket);

        TicketRecord created = new TicketRecord();
        created.setTicketId(ticket.getId());
        created.setRecordType(TicketRecordType.CREATE.name());
        created.setOperatorType(OperatorType.USER.name());
        created.setOperatorId(userId);
        created.setNewStatus(ticket.getStatus());
        history.save(created);
        //自动分配工单
        assignIfAvailable(ticket);
        return Result.success(ticket.getTicketNo());
    }

    /**
     * 自动分配工单
     * @param ticket
     */
    private void assignIfAvailable(Ticket ticket) {
        //查询可用id,mapper里面定义了sql语句
        List<Long> candidates = baseMapper.lockAvailableSupportIds();
        if (candidates.isEmpty()) {
            return;
        }
        Long assigneeId = baseMapper.leastLoadedSupport(candidates);

        lambdaUpdate().eq(Ticket::getId, ticket.getId())
                .set(Ticket::getAssigneeId, assigneeId)
                .set(Ticket::getStatus, TicketStatus.PROCESSING.name()).update();
        TicketRecord assigned = new TicketRecord();

        assigned.setTicketId(ticket.getId());
        assigned.setRecordType(TicketRecordType.ASSIGN.name());
        assigned.setOperatorType(OperatorType.SYSTEM.name());
        assigned.setNewAssigneeId(assigneeId);
        assigned.setOldStatus(TicketStatus.PENDING.name());
        assigned.setNewStatus(TicketStatus.PROCESSING.name());
        history.save(assigned);
        markConversationTransferred(ticket);
    }


    /**
     * 更改会话状态，抽取出来，主要自动分配和手动分配，如果来源于ai会话，都需要把会话结束
     * @param ticket
     */
    private void markConversationTransferred(Ticket ticket) {
        if (ticket.getSourceConversationId() != null) {
            conversations.update(Wrappers.<AiConversation>lambdaUpdate()
                    .eq(AiConversation::getId, ticket.getSourceConversationId())
                    .eq(AiConversation::getUserId, ticket.getUserId())
                    .eq(AiConversation::getStatus, AiConversationStatus.ACTIVE.name())
                    .set(AiConversation::getStatus, AiConversationStatus.TRANSFERRED.name())
                    .set(AiConversation::getUpdateTime, LocalDateTime.now()));
        }
    }

    /**
     * 查询工单
     * @param query
     * @return
     */
    @Override
    public Result<PageResult<Ticket>> listTickets(TicketQueryDTO query) {
        Long id = BaseContext.getCurrentId();
        String role = BaseContext.getCurrentRole();
        if (!hasTicketAccess(id, role)) {
            return Result.failure("无工单访问权限，请确认登录身份");
        }
        Integer page = query.getPage();
        Integer size = query.getPageSize();
        if (page == null || size == null || page < 1 || size < 1) {
            return Result.failure("页码和每页数量必须为正整数");
        }
        String status = query.getStatus();
        boolean activeOnly = "ACTIVE".equals(status);
        if (!activeOnly && invalidFilter(status, TicketStatus.values())) {
            return Result.failure("工单状态不合法");
        }
        if (invalidFilter(query.getCategory(), TicketCategory.values())) {
            return Result.failure("工单分类不合法");
        }
        if (invalidFilter(query.getPriority(), TicketPriority.values())) {
            return Result.failure("工单优先级不合法");
        }
        var filter = Wrappers.<Ticket>lambdaQuery()
                .eq("USER".equals(role), Ticket::getUserId, id)
                .eq("SUPPORT".equals(role), Ticket::getAssigneeId, id)
                .eq(StringUtils.hasText(query.getTicketNo()), Ticket::getTicketNo, query.getTicketNo())
                .like(StringUtils.hasText(query.getTitle()), Ticket::getTitle, query.getTitle())
                .eq(!activeOnly && StringUtils.hasText(status), Ticket::getStatus, status)
                .in(activeOnly, Ticket::getStatus, TicketStatus.PENDING.name(), TicketStatus.PROCESSING.name(),
                        TicketStatus.WAITING_CONFIRMATION.name())
                .eq(StringUtils.hasText(query.getCategory()), Ticket::getCategory, query.getCategory())
                .eq(StringUtils.hasText(query.getPriority()), Ticket::getPriority, query.getPriority())
                .orderByDesc(Ticket::getCreateTime, Ticket::getId);
        Page<Ticket> tickets = PageHelper.startPage(page, size).doSelectPage(() -> list(filter));
        fillNicknames(tickets, List.of());
        PageResult<Ticket> result = new PageResult<>();
        result.setTotal(tickets.getTotal());
        result.setRecords(tickets);
        return Result.success(result);
    }

    private boolean invalidFilter(String value, Enum<?>[] allowed) {
        return StringUtils.hasText(value) && Arrays.stream(allowed).noneMatch(item -> item.name().equals(value));
    }

    private boolean hasTicketAccess(Long id, String role) {
        return id != null && ("USER".equals(role) || "SUPPORT".equals(role) || "ADMIN".equals(role));
    }

    /**
     * 管理员手动分配（首次/二次分配）
     * @param ticketNo
     * @param assigneeId
     * @return
     */
    @Override
    @Transactional
    public Result<Void> assign(String ticketNo, Long assigneeId) {
        Long adminId = BaseContext.getCurrentId();
        if (adminId == null || !OperatorType.ADMIN.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("无权限执行该操作");
        }
        if (!StringUtils.hasText(ticketNo) || !TICKET_NO.matcher(ticketNo).matches()) {
            return Result.failure("工单编号不合法");
        }
        if (assigneeId == null || assigneeId <= 0) {
            return Result.failure("assigneeId 必须为正整数");
        }
        // 串行化同一工单的分配，确保历史记录中的原负责人准确。
        Ticket ticket = lockTicket(ticketNo);
        if (ticket == null) {
            return Result.failure("工单不存在");
        }
        boolean pending = TicketStatus.PENDING.name().equals(ticket.getStatus());
        if (!pending && !TicketStatus.PROCESSING.name().equals(ticket.getStatus())) {
            return Result.failure("当前工单状态不支持分配");
        }
        SysUser target = users.selectList(Wrappers.<SysUser>lambdaQuery()
                .select(SysUser::getRole, SysUser::getStatus, SysUser::getNickname).eq(SysUser::getId, assigneeId)
                .last("FOR SHARE")).stream().findFirst().orElse(null);
        if (target == null) {
            return Result.failure("目标客服不存在");
        }
        if (!OperatorType.SUPPORT.name().equals(target.getRole())) {
            return Result.failure("目标用户不是客服");
        }
        if (!Integer.valueOf(1).equals(target.getStatus())) {
            return Result.failure("该客服已被禁用");
        }
        if (Objects.equals(ticket.getAssigneeId(), assigneeId)) {
            return Result.failure("该客服已是当前工单的负责人");
        }

        String newStatus = TicketStatus.PROCESSING.name();
        //修改工单
        lambdaUpdate().eq(Ticket::getId, ticket.getId())
                .set(Ticket::getAssigneeId, assigneeId).set(Ticket::getStatus, newStatus).update();
        //添加工单记录
        TicketRecord record = new TicketRecord();
        record.setTicketId(ticket.getId());
        record.setOperatorType(OperatorType.ADMIN.name());
        record.setOperatorId(adminId);
        record.setRecordType(TicketRecordType.ASSIGN.name());
        record.setOldAssigneeId(ticket.getAssigneeId());
        record.setNewAssigneeId(assigneeId);
        record.setOldStatus(ticket.getStatus());
        record.setNewStatus(newStatus);
        record.setContent(pending ? "管理员分配工单" : "管理员重新分配工单");
        history.save(record);
        if (pending) {
            markConversationTransferred(ticket);
        }
        //发布
        events.publishEvent(TicketNotification.to(pending ? "TICKET_ASSIGNED" : "TICKET_REASSIGNED",
                ticketNo, new WebSocketMessage.Assignment(assigneeId, target.getNickname(), newStatus),
                ticket.getUserId(), assigneeId, ticket.getAssigneeId()));
        return Result.success();
    }

    /**工单详情
     *
     * @param ticketNo
     * @return
     */
    @Override
    public Result<TicketDetailVO> detail(String ticketNo) {
        String role = BaseContext.getCurrentRole();
        Long viewer = BaseContext.getCurrentId();
        if (!hasTicketAccess(viewer, role)) {
            return Result.failure("无权查看该工单");
        }
        if (!StringUtils.hasText(ticketNo) || !TICKET_NO.matcher(ticketNo).matches()) {
            return Result.failure("工单编号不合法");
        }
        Ticket ticket = getOne(Wrappers.<Ticket>lambdaQuery().eq(Ticket::getTicketNo, ticketNo));
        if (ticket == null) {
            return Result.failure("工单不存在");
        }
        if (("USER".equals(role) && !viewer.equals(ticket.getUserId()))
                || ("SUPPORT".equals(role) && !viewer.equals(ticket.getAssigneeId()))) {
            return Result.failure("无权查看该工单");
        }
        List<TicketRecord> records = history.lambdaQuery().eq(TicketRecord::getTicketId, ticket.getId())
                .orderByAsc(TicketRecord::getCreateTime, TicketRecord::getId).list();
        fillNicknames(List.of(ticket), records);
        TicketDetailVO detail = new TicketDetailVO();
        detail.setTicket(ticket);
        detail.setRecords(records);
        return Result.success(detail);
    }

    /**
     * 填充昵称
     * @param tickets
     * @param records
     */
    private void fillNicknames(List<Ticket> tickets, List<TicketRecord> records) {
        Set<Long> ids = new HashSet<>();
        for (Ticket ticket : tickets) {
            ids.add(ticket.getUserId());
            ids.add(ticket.getAssigneeId());
        }
        for (TicketRecord record : records) {
            if (!OperatorType.SYSTEM.name().equals(record.getOperatorType())) {
                ids.add(record.getOperatorId());
            }
            ids.add(record.getOldAssigneeId());
            ids.add(record.getNewAssigneeId());
        }
        ids.remove(null);
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            users.selectList(Wrappers.<SysUser>lambdaQuery().select(SysUser::getId, SysUser::getNickname)
                    .in(SysUser::getId, ids)).forEach(user -> names.put(user.getId(), user.getNickname()));
        }
        for (Ticket ticket : tickets) {
            ticket.setUserNickname(names.get(ticket.getUserId()));
            ticket.setAssigneeNickname(names.get(ticket.getAssigneeId()));
        }
        for (TicketRecord record : records) {
            record.setOperatorNickname(OperatorType.SYSTEM.name().equals(record.getOperatorType())
                    ? "系统" : names.get(record.getOperatorId()));
            record.setOldAssigneeNickname(names.get(record.getOldAssigneeId()));
            record.setNewAssigneeNickname(names.get(record.getNewAssigneeId()));
        }
    }
}
