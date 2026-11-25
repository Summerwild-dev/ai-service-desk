package com.aidesk.aiservicedesk.controller;

import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.UserDTO;
import com.aidesk.aiservicedesk.service.UserService;
import com.aidesk.aiservicedesk.vo.LoginVo;
import com.aidesk.aiservicedesk.vo.UserVO;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/user")
public class UserController {
    @Autowired
    private UserService userService;

    @PostMapping("/login")
    public Result<LoginVo> login(@RequestBody UserDTO userDto) {
        return userService.login(userDto);
    }

    @GetMapping("/me")
    public Result<UserVO> getCurrentUser() {
        return userService.getCurrentUser();
    }

    @GetMapping("/support/list")
    public Result<List<UserVO>> listSupport() {
        return userService.listSupport();
    }

    @PutMapping("/me")
    public Result<Void> updateProfile(@RequestBody UserDTO userDto) {
        return userService.updateProfile(userDto);
    }

    @PutMapping("/password")
    public Result<Void> updatePassword(@RequestBody UserDTO userDto) {
        return userService.updatePassword(userDto);
    }
}
