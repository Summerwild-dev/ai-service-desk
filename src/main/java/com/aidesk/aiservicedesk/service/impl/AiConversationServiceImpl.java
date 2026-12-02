package com.aidesk.aiservicedesk.service.impl;

import com.aidesk.aiservicedesk.ai.tool.CurrentUserTool;
import com.aidesk.aiservicedesk.ai.tool.HumanSupportTool;
import com.aidesk.aiservicedesk.ai.tool.MyTicketsTool;
import com.aidesk.aiservicedesk.ai.tool.TicketQueryTool;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.vo.ChatVO;
import com.aidesk.aiservicedesk.entity.AiConversation;
import com.aidesk.aiservicedesk.entity.AiMessage;
import com.aidesk.aiservicedesk.entity.Ticket;
import com.aidesk.aiservicedesk.service.TicketService;
import java.util.List;
import java.util.Collections;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.AiConversationContext;
import com.aidesk.aiservicedesk.enums.AiConversationStatus;
import com.aidesk.aiservicedesk.enums.OperatorType;
import com.aidesk.aiservicedesk.mapper.AiConversationMapper;
import com.aidesk.aiservicedesk.service.AiConversationService;
import com.aidesk.aiservicedesk.service.AiMessageService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AiConversationServiceImpl extends ServiceImpl<AiConversationMapper, AiConversation>
        implements AiConversationService {
    private static final String INACCESSIBLE = "会话不存在或无权访问";

    @Autowired
    private AiMessageService messageService;
    @Autowired
    private TicketService ticketService;
    // Spring AI 自动配置的底层模型，直接注入使用
    @Autowired
    private ChatModel chatModel;

    // 基于 ChatModel 构建的高级客户端
    // 通过 Builder 配置系统提示词、RAG Advisor 和 Tools
    private ChatClient chatClient;

    @Autowired
    void configureChatClient(ChatClient.Builder builder, CurrentUserTool currentUserTool,
                             TicketQueryTool ticketQueryTool, MyTicketsTool myTicketsTool, HumanSupportTool humanSupportTool,
                             QuestionAnswerAdvisor knowledgeAdvisor) {
        chatClient = builder.defaultSystem("""
                        你是 AI Service Desk 的智能客服，负责账号、工单、人工客服及用户遇到的业务问题。
                        解释业务规则时依据知识库；资料不足时如实说明，不编造规则。
                        个人信息、工单状态及人工转接结果以工具返回的真实数据为准。
                        即使没有检索到资料，也可按工具说明查询或办理用户明确要求的服务。
                        """)
                .defaultAdvisors(knowledgeAdvisor)
                .defaultTools(currentUserTool, ticketQueryTool, myTicketsTool, humanSupportTool).build();
    }

    @Autowired
    private TransactionTemplate transactions;
    /**
     * ai权限是否打开
     */
    @Value("${ai.enabled:false}")
    private boolean aiEnabled;

    /**
     * ai聊天（返回完整回复）
     * @param conversationId
     * @param content
     * @return
     */
    @Override
    public Result<ChatVO> chat(Long conversationId, String content) {
        Result<ChatTurn> prepared = prepareTurn(conversationId, content);
        if (prepared.getCode() == 0) {
            return Result.failure(prepared.getMessage());
        }
        ChatTurn turn = prepared.getData();
        String reply;
        RuntimeException modelFailure = null;
        String ticketNo;
        try {
            AiConversationContext.setConversationId(turn.conversationId());
            reply = chatClient.prompt().messages(turn.context()).call().content();
        } catch (RuntimeException ex) {
            modelFailure = ex;
            reply = null;
        } finally {
            ticketNo = AiConversationContext.getTicketNo();
            AiConversationContext.removeConversationId();
        }
        return finishChat(turn, reply, modelFailure, ticketNo);
    }
    //决定回复是否要保存，
    private Result<ChatVO> finishChat(ChatTurn turn, String reply, RuntimeException modelFailure, String ticketNo) {
        if (modelFailure != null) {
            if (ticketNo == null) {
                throw modelFailure;
            }
            log.warn("工单 {} 已创建，但模型最终回复失败", ticketNo, modelFailure);
        }
        return transactions.execute(tx -> {
            AiConversation conversation = lockConversation(turn.conversationId(), turn.userId());
            if (conversation == null) {
                return Result.failure(INACCESSIBLE);
            }
            String status = conversation.getStatus();
            if (AiConversationStatus.TRANSFERRED.name().equals(status)) {
                return Result.success(new ChatVO(null, status, ticketNo));
            }
            // 建单已提交，模型随后抛出异常；保留业务结果，不写入助手消息。
            if (modelFailure != null) {
                return Result.success(new ChatVO(null, status, ticketNo));
            }
            if (!StringUtils.hasText(reply)) {
                return Result.failure("模型未返回回复，已保留你的问题");
            }
            Result<String> saved = appendCurrentReply(turn, conversation, reply);
            if (saved.getCode() == 0 && ticketNo == null) {
                return Result.failure(saved.getMessage());
            }
            return Result.success(new ChatVO(saved.getData(), status, ticketNo));
        });
    }
    //把返回的上下文以及最后一条消息ID封装
    private record ChatTurn(Long conversationId, Long userId, Long questionId, Message[] context) {

    }

    /**
     * ai聊天，SSE流式
     * @param conversationId
     * @param content
     * @return
     */
    @Override
    public Flux<ServerSentEvent<Result<String>>> streamChat(Long conversationId, String content) {
        // 在请求线程读取登录信息，异步回调只使用本轮已验证的身份。
        Result<ChatTurn> prepared = prepareTurn(conversationId, content);
        if (prepared.getCode() == 0) {
            return Flux.just(event("error", Result.failure(prepared.getMessage())));
        }
        ChatTurn turn = prepared.getData();
        StringBuilder reply = new StringBuilder();
        return Flux.defer(() -> chatModel.stream(new Prompt(turn.context())))
                //处理ai回复响应
                .<String>handle((response, sink) -> {
                    var generation = response.getResult();
                    if (generation != null && generation.getOutput() != null) {
                        String text = generation.getOutput().getText();
                        if (text != null && !text.isEmpty()) {
                            sink.next(text);
                        }
                    }
                })
                //每流出一个数据，则显示给前端
                .map(text -> {
                    reply.append(text);
                    return event("delta", Result.success(text));
                })
                // 只有上游正常结束才执行落库；取消订阅和异常都不会保存半截回复。
                .concatWith(Mono.fromCallable(() -> {
                    Result<String> saved = saveReply(turn, reply.toString());
                    return saved.getCode() == 1 ? event("done", Result.success(null)) : event("error", saved);
                }).subscribeOn(Schedulers.boundedElastic()))//交给阻塞式线程落库
                .onErrorResume(ex -> {
                    log.error("AI 流式对话失败，会话 ID：" + conversationId, ex);
                    return Mono.just(event("error", Result.failure("未能完成回复，已保留你的问题")));
                });
    }
    //封装SSE消息
    private static ServerSentEvent<Result<String>> event(String name, Result<String> result) {
        return ServerSentEvent.builder(result).event(name).build();
    }

    /**
     * 保存用户信息并生成上下文返回
     * @param conversationId
     * @param content
     * @return
     */
    private Result<ChatTurn> prepareTurn(Long conversationId, String content) {
        if (!isUser()) {
            return Result.failure("无权限执行该操作");
        }
        if (!aiEnabled) {
            return Result.failure("AI服务暂未开放");
        }
        if (!StringUtils.hasText(content)) {
            return Result.failure("消息内容不能为空");
        }
        Long userId = BaseContext.getCurrentId();
        //事务操作，主要是返回最近20条信息，保存新消息并返回20条最新消息，这是个事务，多条sql语句
        return transactions.execute(tx -> {
            AiConversation conversation = lockConversation(conversationId, userId);
            if (conversation == null) {
                return Result.failure(INACCESSIBLE);
            }
            if (AiConversationStatus.TRANSFERRED.name().equals(conversation.getStatus())) {
                return Result.failure("当前会话已转接人工客服，请等待人工客服处理");
            }
            //第一条消息，设置标题
            if (conversation.getLastMessageTime() == null && "新会话".equals(conversation.getTitle())) {
                //去掉首尾空白字符
                String question = content.strip();
                //最多截取30个字符，.codePointCount计算unicode吗点
                int length = Math.min(30, question.codePointCount(0, question.length()));
                //question.offsetByCodePoints，一个表情符号占两个unocode，截取时注意位置
                conversation.setTitle(question.substring(0, question.offsetByCodePoints(0, length)));
            }
            //不是第一条消息，不需要设置标题，直接保存用户信息
            Long questionId = appendText(conversation, "USER", content);
            List<AiMessage> recent = messageService.lambdaQuery().eq(AiMessage::getConversationId, conversationId)
                    .eq(AiMessage::getMessageType, "TEXT").in(AiMessage::getRole, "USER", "ASSISTANT")
                    .orderByDesc(AiMessage::getCreateTime, AiMessage::getId).last("LIMIT 20").list();
            Collections.reverse(recent);
            Message[] context = recent.stream().map(message -> "USER".equals(message.getRole())
                    ? new UserMessage(message.getContent()) : new AssistantMessage(message.getContent()))
                    .toArray(Message[]::new);
            return Result.success(new ChatTurn(conversationId, userId, questionId, context));
        });
    }

    // 网络调用在两个短事务之间。模型失败时保留用户已发送的问题。保存ai回复（流式）
    private Result<String> saveReply(ChatTurn turn, String reply) {
        log.info("准备保存AI回复，会话ID：{}，时间：{}", turn.conversationId(), LocalDateTime.now());
        if (!StringUtils.hasText(reply)) {
            return Result.failure("模型未返回回复，已保留你的问题");
        }
        Result<String> saved = transactions.execute(tx -> {
            AiConversation conversation = lockConversation(turn.conversationId(), turn.userId());
            if (conversation == null) {
                return Result.failure(INACCESSIBLE);
            }
            return appendCurrentReply(turn, conversation, reply);
        });
        if (saved.getCode() == 1) {
            log.info("AI回复保存完成，会话ID：{}，时间：{}", turn.conversationId(), LocalDateTime.now());
        }
        return saved;
    }
    //判断ai回复期间是否再次发送消息
    private Result<String> appendCurrentReply(ChatTurn turn, AiConversation conversation, String reply) {
        if (messageService.lambdaQuery().eq(AiMessage::getConversationId, turn.conversationId())
                .gt(AiMessage::getId, turn.questionId()).exists()) {
            return Result.failure("会话已有新消息，本次回复未保存");
        }
        appendText(conversation, "ASSISTANT", reply);
        return Result.success(reply);
    }

    /**
     * 查询用户对应会话，并锁住，防止其余操作
     * @param conversationId
     * @param userId
     * @return
     */
    private AiConversation lockConversation(Long conversationId, Long userId) {
        return baseMapper.selectList(Wrappers.<AiConversation>lambdaQuery()
                .eq(AiConversation::getId, conversationId).eq(AiConversation::getUserId, userId)
                .last("FOR UPDATE")).stream().findFirst().orElse(null);
    }

    /**保存ai回复
     * ai会话发消息，保存message并修改conversation相关信息
     * @param conversation
     * @param role
     * @param content
     */
    private Long appendText(AiConversation conversation, String role, String content) {
        LocalDateTime now = LocalDateTime.now();
        AiMessage message = new AiMessage();
        message.setConversationId(conversation.getId());
        message.setRole(role);
        message.setContent(content);
        message.setMessageType("TEXT");
        message.setCreateTime(now);
        messageService.save(message);
        conversation.setLastMessageTime(now);
        conversation.setUpdateTime(now);
        updateById(conversation);
        return message.getId();
    }

    /**
     * 校验用户权限
     * @return
     */
    private boolean isUser() {
        return BaseContext.getCurrentId() != null && OperatorType.USER.name().equals(BaseContext.getCurrentRole());
    }

    /**
     * 创建会话
     * @return
     */
    @Override
    public Result<Long> createConversation() {
        if (!isUser()) {
            return Result.failure("无权限执行该操作");
        }
        AiConversation conversation = new AiConversation();
        conversation.setUserId(BaseContext.getCurrentId());
        conversation.setTitle("新会话");
        conversation.setStatus(AiConversationStatus.ACTIVE.name());
        save(conversation);
        return Result.success(conversation.getId());
    }

    /**
     * 查看我的所有会话
     * @return
     */
    @Override
    public Result<List<AiConversation>> listMine() {
        if (!isUser()) {
            return Result.failure("无权限执行该操作");
        }
        return Result.success(lambdaQuery().eq(AiConversation::getUserId, BaseContext.getCurrentId())
                .orderByDesc(AiConversation::getLastMessageTime, AiConversation::getId).list());
    }

    /**
     * 查看会话所有信息
     * @param conversationId
     * @return
     */
    @Override
    @Transactional(readOnly = true)
    public Result<List<AiMessage>> messages(Long conversationId) {
        Long viewer = BaseContext.getCurrentId();
        String role = BaseContext.getCurrentRole();
        boolean support = OperatorType.SUPPORT.name().equals(role);
        if (viewer == null || (!support && !OperatorType.USER.name().equals(role))) {
            return Result.failure("无权限执行该操作");
        }
        AiConversation conversation = lambdaQuery().select(AiConversation::getUserId)
                .eq(AiConversation::getId, conversationId)
                .eq(!support, AiConversation::getUserId, viewer).one();
        if (conversation == null) {
            return Result.failure(INACCESSIBLE);
        }
        // 客服的读取权限随关联工单的当前负责人变化。
        if (support && !ticketService.lambdaQuery()
                .eq(Ticket::getSourceConversationId, conversationId)
                .eq(Ticket::getUserId, conversation.getUserId())
                .eq(Ticket::getAssigneeId, viewer).exists()) {
            return Result.failure(INACCESSIBLE);
        }
        return Result.success(messageService.lambdaQuery().eq(AiMessage::getConversationId, conversationId)
                .orderByAsc(AiMessage::getCreateTime, AiMessage::getId).list());
    }

    /**
     * 删除会话
     * @param conversationId
     * @return
     */
    @Override
    @Transactional
    public Result<Void> deleteConversation(Long conversationId) {
        if (!isUser()) {
            return Result.failure("无权限执行该操作");
        }
        // 删除前锁定当前用户的会话，避免并发请求重复删除。
        boolean missing = baseMapper.selectList(Wrappers.<AiConversation>lambdaQuery()
                .select(AiConversation::getId).eq(AiConversation::getId, conversationId)
                .eq(AiConversation::getUserId, BaseContext.getCurrentId())
                .last("FOR UPDATE")).isEmpty();
        if (missing) {
            return Result.failure(INACCESSIBLE);
        }
        messageService.remove(Wrappers.<AiMessage>lambdaQuery().eq(AiMessage::getConversationId, conversationId));
        removeById(conversationId);
        return Result.success();
    }
}
