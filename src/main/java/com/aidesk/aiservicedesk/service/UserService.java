package com.aidesk.aiservicedesk.service;

import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.dto.UserDTO;
import com.aidesk.aiservicedesk.entity.SysUser;
import com.baomidou.mybatisplus.spring.service.IService;
import com.aidesk.aiservicedesk.vo.LoginVo;
import com.aidesk.aiservicedesk.vo.UserVO;
import java.util.List;

public interface UserService extends IService<SysUser> {
    Result<LoginVo> login(UserDTO userDto);
    Result<UserVO> getCurrentUser();
    Result<List<UserVO>> listSupport();
    Result<Void> updateProfile(UserDTO userDto);
    Result<Void> updatePassword(UserDTO userDto);
}
