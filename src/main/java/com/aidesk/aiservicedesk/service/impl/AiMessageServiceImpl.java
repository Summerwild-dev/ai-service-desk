package com.aidesk.aiservicedesk.service.impl;

import com.aidesk.aiservicedesk.entity.AiMessage;
import com.aidesk.aiservicedesk.mapper.AiMessageMapper;
import com.aidesk.aiservicedesk.service.AiMessageService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

@Service
public class AiMessageServiceImpl extends ServiceImpl<AiMessageMapper, AiMessage> implements AiMessageService {
}
