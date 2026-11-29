package com.aidesk.aiservicedesk.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("ticket_record")
public class TicketRecord {
    /** 主键 ID。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属工单 ID。 */
    private Long ticketId;

    /** 操作人 ID。 */
    private Long operatorId;

    /** 操作人类型。 */
    private String operatorType;

    /** 记录类型。 */
    private String recordType;

    /** 记录内容。 */
    private String content;

    /** 变更前的工单状态。 */
    private String oldStatus;

    /** 变更后的工单状态。 */
    private String newStatus;

    /** 变更前的处理人 ID。 */
    private Long oldAssigneeId;

    /** 变更后的处理人 ID。 */
    private Long newAssigneeId;

    /** 创建时间，由数据库维护。 */
    private LocalDateTime createTime;

    /** 操作人昵称，非表字段。 */
    @TableField(exist = false)
    private String operatorNickname;
    @TableField(exist = false)
    private String oldAssigneeNickname;
    @TableField(exist = false)
    private String newAssigneeNickname;
}
