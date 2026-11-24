package com.aidesk.aiservicedesk.dto;


import lombok.Data;


@Data
public class UserDTO {

    private String username;

    private String password;

    private String nickname;

    private String phone;
}