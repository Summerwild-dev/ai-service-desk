package com.aidesk.aiservicedesk.service.impl;

import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.entity.AiConversation;
import com.aidesk.aiservicedesk.entity.AiMessage;
import java.util.List;
import java.util.Collections;
import java.time.LocalDateTime;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.enums.OperatorType;
import com.aidesk.aiservicedesk.mapper.AiConversationMapper;
import com.aidesk.aiservicedesk.service.AiConversationService;
import com.aidesk.aiservicedesk.service.AiMessageService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiConversationServiceImpl extends ServiceImpl<AiConversationMapper, AiConversation>
        implements AiConversationService {
    private static final String INACCESSIBLE = "会话不存在或无权访问";

    @Autowired
    private AiMessageService messageService;
    //spring容器直接注入
    @Autowired
    private ChatModel chatModel;

    @Autowired
    private TransactionTemplate transactions;
    /**
     * ai权限是否打开
     */
    @Value("${ai.enabled:false}")
    private boolean aiEnabled;

    /**
     * ai会话（返回完整回复）
     * @param conversationId
     * @param content
     * @return
     */
    @Override
    public Result<String> chat(Long conversationId, String content) {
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
        List<AiMessage> recent = transactions.execute(tx -> {
            AiConversation conversation = lockConversation(conversationId, userId);
            if (conversation == null) {
                return null;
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
            appendText(conversation, "USER", content);
            return messageService.lambdaQuery().eq(AiMessage::getConversationId, conversationId)
                    .eq(AiMessage::getMessageType, "TEXT").in(AiMessage::getRole, "USER", "ASSISTANT")
                    .orderByDesc(AiMessage::getCreateTime, AiMessage::getId).last("LIMIT 20").list();
        });
        if (recent == null) {
            return Result.failure(INACCESSIBLE);
        }
        //转换一下，要给大模型读取
        Collections.reverse(recent);
        //最后一条消息的id
        Long questionId = recent.get(recent.size() - 1).getId();
        //spring ai接口，转换成上下文
        Message[] context = recent.stream().map(message -> "USER".equals(message.getRole())
                ? new UserMessage(message.getContent()) : new AssistantMessage(message.getContent()))
                .toArray(Message[]::new);

        // 网络调用在两个短事务之间。模型失败时保留用户已发送的问题。
        String reply = chatModel.call(context);
        if (!StringUtils.hasText(reply)) {
            return Result.failure("模型未返回回复，已保留你的问题");
        }
        return transactions.execute(tx -> {
            AiConversation conversation = lockConversation(conversationId, userId);
            if (conversation == null) {
                return Result.failure(INACCESSIBLE);
            }
            // 等待模型期间可能收到新问题，旧回复不能插到新一轮对话之后。
            if (messageService.lambdaQuery().eq(AiMessage::getConversationId, conversationId)
                    .gt(AiMessage::getId, questionId).exists()) {
                return Result.failure("会话已有新消息，本次回复未保存");
            }
            appendText(conversation, "ASSISTANT", reply);
            return Result.success(reply);
        });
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

    /**
     * ai会话发消息，保存message并修改conversation相关信息
     * @param conversation
     * @param role
     * @param content
     */
    private void appendText(AiConversation conversation, String role, String content) {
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
        if (!isUser()) {
            return Result.failure("无权限执行该操作");
        }
        boolean visible = lambdaQuery().eq(AiConversation::getId, conversationId)
                .eq(AiConversation::getUserId, BaseContext.getCurrentId()).exists();
        if (!visible) {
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
