package com.aidesk.aiservicedesk.service.impl;

import com.aidesk.aiservicedesk.entity.TicketRecord;
import com.aidesk.aiservicedesk.mapper.TicketRecordMapper;
import com.aidesk.aiservicedesk.service.TicketRecordService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

@Service
public class TicketRecordServiceImpl extends ServiceImpl<TicketRecordMapper, TicketRecord> implements TicketRecordService {
}
