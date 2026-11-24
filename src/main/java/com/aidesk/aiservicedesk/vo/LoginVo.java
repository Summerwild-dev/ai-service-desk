package com.aidesk.aiservicedesk.vo;

import lombok.Data;

@Data
public class LoginVo {

    private String token;

    private UserVO user;
}
