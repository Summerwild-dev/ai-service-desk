package com.aidesk.aiservicedesk.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("ticket")
public class Ticket {
    /** 主键 ID。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 工单编号。 */
    private String ticketNo;

    /** 人工转接来源，普通工单为空。 */
    private Long sourceConversationId;

    /** 工单标题。 */
    private String title;

    /** 工单内容。 */
    private String content;

    /** 工单分类。 */
    private String category;

    /** 工单优先级。 */
    private String priority;

    /** 工单状态。 */
    private String status;

    /** 提交用户 ID。 */
    private Long userId;

    /** 处理人 ID。 */
    private Long assigneeId;

    /** 创建时间，由数据库维护。 */
    private LocalDateTime createTime;

    /** 更新时间，由数据库维护。 */
    private LocalDateTime updateTime;

    /** 工单完成时间。 */
    private LocalDateTime finishTime;

    /** 逻辑删除标记，0 为正常，1 为删除。 */
    @TableLogic(value = "0", delval = "1")
    private Integer isDeleted;

    /** 提交用户昵称，非表字段。 */
    @TableField(exist = false)
    private String userNickname;

    /** 处理人昵称，非表字段。 */
    @TableField(exist = false)
    private String assigneeNickname;
}
