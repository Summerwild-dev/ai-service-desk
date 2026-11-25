package com.aidesk.aiservicedesk.common;

import java.util.List;
import lombok.Data;

@Data
public class PageResult<T> {
    /** 符合查询条件的记录总数。 */
    private Long total;

    /** 当前页的记录。 */
    private List<T> records;
}
