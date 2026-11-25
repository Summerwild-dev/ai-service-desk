package com.aidesk.aiservicedesk.mapper;

import com.aidesk.aiservicedesk.entity.Ticket;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface TicketMapper extends BaseMapper<Ticket> {
    // 按固定顺序锁定候选人，串行化并发创建工单时的分配决策。
    List<Long> lockAvailableSupportIds();

    Long leastLoadedSupport(@Param("ids") List<Long> ids);
}
