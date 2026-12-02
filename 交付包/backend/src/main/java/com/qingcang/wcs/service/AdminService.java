package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.RoleSaveReq;
import com.qingcang.wcs.dto.RoleVO;
import com.qingcang.wcs.dto.UserSaveReq;
import com.qingcang.wcs.dto.UserVO;
import com.qingcang.wcs.entity.Role;
import com.qingcang.wcs.entity.User;
import com.qingcang.wcs.mapper.RoleMapper;
import com.qingcang.wcs.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 系统维护：用户（P18）与角色（P19）。
 * 角色被用户引用时禁止删除；admin 账号与 ROLE-ADMIN 角色受保护（不可停用 / 删除）。
 * 口令仅做 SHA-256 摘要（演示环境，不接入真实认证框架）。
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    /** 管理员重置 / 新建用户后的初始口令 */
    public static final String DEFAULT_PASSWORD = "quic@2025";
    private static final String ADMIN_ACCOUNT = "admin";
    private static final String ADMIN_ROLE = "ROLE-ADMIN";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;

    // ---------------- 用户 ----------------

    public List<UserVO> listUsers(String keyword, String roleCode, String dept, String status) {
        LambdaQueryWrapper<User> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(User::getAccount, kw).or().like(User::getName, kw)
                    .or().like(User::getPhone, kw));
        }
        if (StringUtils.hasText(roleCode)) {
            w.eq(User::getRoleCode, roleCode);
        }
        if (StringUtils.hasText(dept)) {
            w.eq(User::getDept, dept);
        }
        if (StringUtils.hasText(status)) {
            w.eq(User::getStatus, status);
        }
        // 列表统一按创建时间倒序
        List<User> users = userMapper.selectList(w.orderByDesc(User::getCreatedAt)
                .orderByAsc(User::getAccount));
        Map<String, String> roleNames = roleMapper.selectList(null).stream()
                .collect(Collectors.toMap(Role::getCode, Role::getName, (a, b) -> a));
        return users.stream().map(u -> toUserVO(u, roleNames.get(u.getRoleCode()))).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO createUser(UserSaveReq req, String operator) {
        String account = req.getAccount() == null ? null : req.getAccount().trim();
        if (!StringUtils.hasText(account)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "用户账号不能为空");
        }
        if (userMapper.selectById(account) != null) {
            throw BizException.of(ErrCode.USER_ACCOUNT_EXISTS, "用户账号 " + account + " 已存在");
        }
        Role role = getRole(req.getRoleCode());
        User u = new User();
        u.setAccount(account);
        fillUser(u, req);
        u.setPwdHash(sha256(DEFAULT_PASSWORD));
        u.setPwdUpdatedAt(LocalDateTime.now());
        u.setLoginCount(0);
        u.setOperator(operator);
        userMapper.insert(u);
        return toUserVO(u, role.getName());
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO updateUser(String account, UserSaveReq req, String operator) {
        User old = getUser(account);
        Role role = getRole(req.getRoleCode());
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getAccount, account)
                .set(User::getName, req.getName().trim())
                .set(User::getRoleCode, role.getCode())
                .set(User::getDept, req.getDept())
                .set(User::getVisibleWarehouses, req.getVisibleWarehouses())
                .set(User::getPhone, req.getPhone())
                .set(User::getExpireAt, req.getExpireAt())
                .set(User::getRemark, req.getRemark())
                .set(StringUtils.hasText(req.getStatus()), User::getStatus, req.getStatus())
                .set(User::getOperator, operator));
        User now = getUser(old.getAccount());
        return toUserVO(now, role.getName());
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO changeUserStatus(String account, String status, String operator) {
        if (!"启用".equals(status) && !"停用".equals(status) && !"锁定".equals(status)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "状态只能是 启用 / 停用 / 锁定");
        }
        User u = getUser(account);
        if (ADMIN_ACCOUNT.equals(u.getAccount()) && !"启用".equals(status)) {
            throw BizException.of(ErrCode.USER_ADMIN_PROTECTED, "内置管理员账号不允许停用或锁定");
        }
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getAccount, u.getAccount())
                .set(User::getStatus, status)
                .set(User::getOperator, operator));
        Role role = roleMapper.selectById(u.getRoleCode());
        return toUserVO(getUser(account), role == null ? null : role.getName());
    }

    /** 管理员重置口令：写入初始口令摘要并返回明文，便于线下告知 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, String> resetPassword(String account, String operator) {
        User u = getUser(account);
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getAccount, u.getAccount())
                .set(User::getPwdHash, sha256(DEFAULT_PASSWORD))
                .set(User::getPwdUpdatedAt, LocalDateTime.now())
                .set(User::getOperator, operator));
        Map<String, String> r = new HashMap<>();
        r.put("account", u.getAccount());
        r.put("tempPassword", DEFAULT_PASSWORD);
        return r;
    }

    // ---------------- 登录 ----------------

    /**
     * 账号口令登录：校验状态 / 有效期 / 口令摘要，成功后回写上次登录时间与次数。
     * 演示环境不签发令牌，前端用返回的账号做操作人（X-Operator）。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserVO login(String account, String password) {
        String acc = account == null ? "" : account.trim();
        if (!StringUtils.hasText(acc) || !StringUtils.hasText(password)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请输入账号与密码");
        }
        User u = userMapper.selectById(acc);
        if (u == null) {
            throw BizException.of(ErrCode.USER_NOT_FOUND, "账号或密码不正确");
        }
        if ("停用".equals(u.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "账号已停用，请联系系统管理员");
        }
        if ("锁定".equals(u.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "账号已锁定，请联系系统管理员解锁");
        }
        if (u.getExpireAt() != null && u.getExpireAt().isBefore(LocalDate.now())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "账号已于 " + u.getExpireAt() + " 到期，请联系系统管理员");
        }
        if (StringUtils.hasText(u.getPwdHash()) && !u.getPwdHash().equals(sha256(password))) {
            throw BizException.of(ErrCode.PARAM_INVALID, "账号或密码不正确");
        }
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getAccount, u.getAccount())
                .set(User::getLastLogin, LocalDateTime.now())
                .setSql("login_count = login_count + 1"));
        User now = getUser(acc);
        Role role = roleMapper.selectById(now.getRoleCode());
        return toUserVO(now, role == null ? null : role.getName());
    }

    /** 本人改密：校验当前口令后写入新口令；只允许改自己的账号（管理员改他人走重置） */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(String account, String oldPassword, String newPassword, String operator) {
        if (StringUtils.hasText(operator) && !operator.equals(account)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "只能修改本人密码，他人密码请用「重置密码」");
        }
        if (!StringUtils.hasText(newPassword) || newPassword.length() < 8) {
            throw BizException.of(ErrCode.PARAM_INVALID, "新密码至少 8 位");
        }
        if (!StringUtils.hasText(oldPassword)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请输入当前密码");
        }
        User u = getUser(account);
        if (StringUtils.hasText(u.getPwdHash()) && !u.getPwdHash().equals(sha256(oldPassword))) {
            throw BizException.of(ErrCode.PARAM_INVALID, "当前密码不正确");
        }
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getAccount, u.getAccount())
                .set(User::getPwdHash, sha256(newPassword))
                .set(User::getPwdUpdatedAt, LocalDateTime.now())
                .set(User::getOperator, u.getAccount()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(String account) {
        User u = getUser(account);
        if (ADMIN_ACCOUNT.equals(u.getAccount())) {
            throw BizException.of(ErrCode.USER_ADMIN_PROTECTED, "内置管理员账号不允许删除");
        }
        userMapper.deleteById(account);
    }

    // ---------------- 角色 ----------------

    public List<RoleVO> listRoles(String keyword, String status) {
        LambdaQueryWrapper<Role> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(Role::getCode, kw).or().like(Role::getName, kw));
        }
        if (StringUtils.hasText(status)) {
            w.eq(Role::getStatus, status);
        }
        // 列表统一按创建时间倒序
        List<Role> roles = roleMapper.selectList(w.orderByDesc(Role::getCreatedAt)
                .orderByAsc(Role::getCode));
        Map<String, Long> userCounts = new HashMap<>();
        userMapper.selectList(null).forEach(u -> userCounts.merge(u.getRoleCode(), 1L, Long::sum));
        return roles.stream().map(r -> toRoleVO(r, userCounts.getOrDefault(r.getCode(), 0L).intValue())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleVO createRole(RoleSaveReq req, String operator) {
        String code = req.getCode() == null ? null : req.getCode().trim();
        if (!StringUtils.hasText(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "角色编码不能为空");
        }
        if (roleMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.ROLE_CODE_EXISTS, "角色编码 " + code + " 已存在");
        }
        Role r = new Role();
        r.setCode(code);
        r.setName(req.getName().trim());
        r.setDataScope(StringUtils.hasText(req.getDataScope()) ? req.getDataScope() : "本仓");
        r.setMenuCount(req.getMenuCount() == null ? 0 : req.getMenuCount());
        r.setButtonCount(req.getButtonCount() == null ? 0 : req.getButtonCount());
        r.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用");
        r.setRemark(req.getRemark());
        r.setOperator(operator);
        roleMapper.insert(r);
        return toRoleVO(r, 0);
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleVO updateRole(String code, RoleSaveReq req, String operator) {
        Role old = getRole(code);
        if (ADMIN_ROLE.equals(old.getCode()) && "停用".equals(req.getStatus())) {
            throw BizException.of(ErrCode.USER_ADMIN_PROTECTED, "系统管理员角色不允许停用");
        }
        roleMapper.update(null, new LambdaUpdateWrapper<Role>()
                .eq(Role::getCode, code)
                .set(Role::getName, req.getName().trim())
                .set(Role::getDataScope, StringUtils.hasText(req.getDataScope()) ? req.getDataScope() : old.getDataScope())
                .set(Role::getMenuCount, req.getMenuCount() == null ? old.getMenuCount() : req.getMenuCount())
                .set(Role::getButtonCount, req.getButtonCount() == null ? old.getButtonCount() : req.getButtonCount())
                .set(Role::getRemark, req.getRemark())
                .set(StringUtils.hasText(req.getStatus()), Role::getStatus, req.getStatus())
                .set(Role::getOperator, operator));
        Role now = getRole(code);
        Long count = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getRoleCode, code));
        return toRoleVO(now, count == null ? 0 : count.intValue());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(String code) {
        Role r = getRole(code);
        if (ADMIN_ROLE.equals(r.getCode())) {
            throw BizException.of(ErrCode.USER_ADMIN_PROTECTED, "系统管理员角色不允许删除");
        }
        Long refs = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getRoleCode, code));
        if (refs != null && refs > 0) {
            throw BizException.of(ErrCode.ROLE_IN_USE,
                    "角色 " + code + " 下仍有 " + refs + " 个用户，禁止删除");
        }
        roleMapper.deleteById(code);
    }

    // ---------------- 内部 ----------------

    private void fillUser(User u, UserSaveReq req) {
        u.setName(req.getName().trim());
        u.setRoleCode(req.getRoleCode());
        u.setDept(req.getDept());
        u.setVisibleWarehouses(req.getVisibleWarehouses());
        u.setPhone(req.getPhone());
        u.setExpireAt(req.getExpireAt());
        u.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用");
        u.setRemark(req.getRemark());
    }

    private User getUser(String account) {
        User u = userMapper.selectById(account);
        if (u == null) {
            throw BizException.of(ErrCode.USER_NOT_FOUND, "用户 " + account + " 不存在");
        }
        return u;
    }

    private Role getRole(String code) {
        if (!StringUtils.hasText(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择所属角色");
        }
        Role r = roleMapper.selectById(code);
        if (r == null) {
            throw BizException.of(ErrCode.ROLE_NOT_FOUND, "角色 " + code + " 不存在");
        }
        return r;
    }

    private UserVO toUserVO(User u, String roleName) {
        UserVO vo = new UserVO();
        vo.setAccount(u.getAccount());
        vo.setName(u.getName());
        vo.setRoleCode(u.getRoleCode());
        vo.setRoleName(roleName);
        vo.setDept(u.getDept());
        vo.setVisibleWarehouses(u.getVisibleWarehouses());
        vo.setPhone(u.getPhone());
        vo.setExpireAt(u.getExpireAt());
        vo.setLastLogin(u.getLastLogin());
        vo.setLoginCount(u.getLoginCount());
        vo.setStatus(u.getStatus());
        vo.setRemark(u.getRemark());
        vo.setOperator(u.getOperator());
        vo.setUpdatedAt(u.getUpdatedAt() == null ? LocalDateTime.now() : u.getUpdatedAt());
        return vo;
    }

    private RoleVO toRoleVO(Role r, int userCount) {
        RoleVO vo = new RoleVO();
        vo.setCode(r.getCode());
        vo.setName(r.getName());
        vo.setDataScope(r.getDataScope());
        vo.setUserCount(userCount);
        vo.setMenuCount(r.getMenuCount());
        vo.setButtonCount(r.getButtonCount());
        vo.setStatus(r.getStatus());
        vo.setRemark(r.getRemark());
        vo.setOperator(r.getOperator());
        vo.setUpdatedAt(r.getUpdatedAt() == null ? LocalDateTime.now() : r.getUpdatedAt());
        return vo;
    }

    private String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest((raw == null ? "" : raw).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : dig) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw BizException.of(ErrCode.SYSTEM_ERROR, "口令摘要计算失败");
        }
    }
}
