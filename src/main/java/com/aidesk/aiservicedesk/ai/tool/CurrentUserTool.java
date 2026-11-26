package com.aidesk.aiservicedesk.ai.tool;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.service.UserService;
import com.aidesk.aiservicedesk.vo.UserVO;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserTool {
    @Autowired
    private UserService userService;

    @Tool(description = "当用户询问自己当前登录的账号、昵称或角色时，读取当前登录用户的基本信息。")
    public Result<AccountInfo> getCurrentUserInfo() {
        if (BaseContext.getCurrentId() == null) {
            return Result.failure("无法获取当前登录身份");
        }
        Result<UserVO> result = userService.getCurrentUser();
        if (result.getCode() == 0) {
            return Result.failure(result.getMessage());
        }
        UserVO user = result.getData();
        return Result.success(new AccountInfo(user.getUsername(), user.getNickname(), user.getRole()));
    }
    //record,这不是数据库实体，也不是业务对象，只是 Tool 返回给 AI 的一份精简账户信息。
    public record AccountInfo(String username, String nickname, String role) {

    }
}
