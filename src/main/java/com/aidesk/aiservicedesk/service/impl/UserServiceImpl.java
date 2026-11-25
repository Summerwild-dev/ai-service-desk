package com.aidesk.aiservicedesk.service.impl;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.JwtUtil;
import com.aidesk.aiservicedesk.dto.UserDTO;
import com.aidesk.aiservicedesk.entity.SysUser;
import com.aidesk.aiservicedesk.common.Result;
import com.aidesk.aiservicedesk.mapper.SysUserMapper;
import com.aidesk.aiservicedesk.service.UserService;
import com.aidesk.aiservicedesk.vo.LoginVo;
import com.aidesk.aiservicedesk.vo.UserVO;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import java.nio.charset.StandardCharsets;
import java.util.List;
import com.aidesk.aiservicedesk.enums.OperatorType;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class UserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements UserService {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    private JwtUtil jwtUtil;

    /**
     * 登录
     * @param userDto
     * @return
     */
    @Override
    public Result<LoginVo> login(UserDTO userDto) {
        String password = userDto.getPassword();
        if (!StringUtils.hasText(userDto.getUsername()) || !StringUtils.hasText(password)) {
            return Result.failure("用户名和密码均为必填项");
        }
        SysUser user = lambdaQuery().eq(SysUser::getUsername, userDto.getUsername()).one();
        if (user == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(password, user.getPassword())) {
            return Result.failure("用户名或密码错误");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            return Result.failure("账号已禁用");
        }
        LoginVo result = new LoginVo();
        result.setUser(toUserVO(user));
        result.setToken(jwtUtil.generateToken(user.getId(), user.getRole()));
        return Result.success(result);
    }

    /**
     * 获取当前用户
     * @return
     */
    @Override
    public Result<UserVO> getCurrentUser() {
        SysUser current = getById(BaseContext.getCurrentId());
        String error = accountError(current);
        if (error != null) {
            return Result.failure(error);
        }
        return Result.success(toUserVO(current));
    }

    /**
     * 修改个人信息
     * @param userDto
     * @return
     */
    @Override
    @Transactional
    public Result<Void> updateProfile(UserDTO userDto) {
        Long id = BaseContext.getCurrentId();
        String error = accountError(lockUser(id));
        if (error != null) {
            return Result.failure(error);
        }
        String nickname = userDto.getNickname();
        String phone = userDto.getPhone();
        if (nickname == null && phone == null) {
            return Result.failure("请至少提供昵称或手机号");
        }
        if (nickname != null && (nickname.isBlank() || nickname.codePointCount(0, nickname.length()) > 50)) {
            return Result.failure("昵称不能为空且不能超过 50 个字符");
        }
        if (phone != null && !phone.matches("1[3-9][0-9]{9}")) {
            return Result.failure("请输入有效的 11 位大陆手机号");
        }
        try {
            lambdaUpdate().eq(SysUser::getId, id)
                    .set(nickname != null, SysUser::getNickname, nickname)
                    .set(phone != null, SysUser::getPhone, phone).update();
        } catch (DuplicateKeyException ex) {
            // 由数据库唯一索引仲裁并发的手机号修改。
            return Result.failure("手机号已被使用");
        }
        return Result.success();
    }

    @Override
    @Transactional
    public Result<Void> updatePassword(UserDTO userDto) {
        Long id = BaseContext.getCurrentId();
        String error = accountError(lockUser(id));
        if (error != null) {
            return Result.failure(error);
        }
        String password = userDto.getPassword();
        if (!StringUtils.hasText(password) || password.codePointCount(0, password.length()) < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return Result.failure("新密码至少 8 个字符，且 UTF-8 编码不能超过 72 字节");
        }
        lambdaUpdate().eq(SysUser::getId, id)
                .set(SysUser::getPassword, passwordEncoder.encode(password)).update();
        return Result.success();
    }

    // 写操作在事务中锁定账号，避免校验后状态发生变化。
    private SysUser lockUser(Long id) {
        return lambdaQuery().eq(SysUser::getId, id).last("FOR UPDATE").one();
    }

    private String accountError(SysUser user) {
        if (user == null) {
            return "用户不存在";
        }
        return Integer.valueOf(1).equals(user.getStatus()) ? null : "账号已禁用";
    }

    /**
     * 查询可用客服
     * @return
     */
    @Override
    public Result<List<UserVO>> listSupport() {
        if (BaseContext.getCurrentId() == null || !OperatorType.ADMIN.name().equals(BaseContext.getCurrentRole())) {
            return Result.failure("无权限执行该操作");
        }
        List<UserVO> support = lambdaQuery().eq(SysUser::getRole, OperatorType.SUPPORT.name())
                .eq(SysUser::getStatus, 1).orderByAsc(SysUser::getId)
                .list().stream().map(this::toUserVO).toList();
        return Result.success(support);
    }

    /**
     * user实体到uservo
     * @param user
     * @return
     */
    private UserVO toUserVO(SysUser user) {
        UserVO result = new UserVO();
        BeanUtils.copyProperties(user, result);
        return result;
    }
}
