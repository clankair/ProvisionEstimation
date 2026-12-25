package com.township.accrual.service;

import com.township.accrual.common.BizException;
import com.township.accrual.repository.BaseDataRepository;
import com.township.accrual.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class UserService {

    private static final Set<String> ROLES = Set.of("SYS_ADMIN", "CITY_ADMIN", "BRANCH_USER");

    private final UserRepository userRepository;
    private final BaseDataRepository baseDataRepository;
    private final LogService logService;
    private final BCryptPasswordEncoder encoder;
    private final String defaultPassword;

    public UserService(UserRepository userRepository, BaseDataRepository baseDataRepository,
                       LogService logService, BCryptPasswordEncoder encoder,
                       @Value("${accrual.auth.default-password:change_me}") String defaultPassword) {
        this.userRepository = userRepository;
        this.baseDataRepository = baseDataRepository;
        this.logService = logService;
        this.encoder = encoder;
        this.defaultPassword = defaultPassword;
    }

    public List<Map<String, Object>> list() {
        return userRepository.findAll();
    }

    public List<Map<String, Object>> listRoles() {
        return userRepository.findRoles();
    }

    public Map<String, Object> save(Map<String, Object> body) {
        Long id = body.get("id") == null ? null : ((Number) body.get("id")).longValue();
        String roleCode = str(body.get("role_code"));
        String realName = str(body.get("real_name"));
        if (realName == null || realName.isBlank()) {
            throw new BizException("姓名不能为空");
        }
        if (roleCode == null || !ROLES.contains(roleCode)) {
            throw new BizException("角色编码非法");
        }
        Long branchId = body.get("branch_id") == null ? null : ((Number) body.get("branch_id")).longValue();
        if ("BRANCH_USER".equals(roleCode)) {
            if (branchId == null) {
                throw new BizException("分公司用户必须指定所属单位");
            }
            if (baseDataRepository.findBranch(branchId) == null) {
                throw new BizException("所属单位不存在");
            }
        } else {
            branchId = null;
        }
        int status = body.get("status") == null ? 1 : ((Number) body.get("status")).intValue();

        if (id == null) {
            String username = str(body.get("username"));
            if (username == null || username.isBlank()) {
                throw new BizException("登录账号不能为空");
            }
            if (userRepository.findByUsernameWithPassword(username.trim()) != null) {
                throw new BizException("登录账号 " + username + " 已存在");
            }
            String rawPwd = str(body.get("password"));
            String pwd = (rawPwd == null || rawPwd.isBlank()) ? defaultPassword : rawPwd;
            userRepository.insert(username.trim(), encoder.encode(pwd), realName.trim(), roleCode, branchId, status);
            logService.success("USER", "CREATE", username, "新增用户 " + realName + "（角色 " + roleCode + "）");
            return userRepository.findByUsername(username.trim());
        }

        Map<String, Object> exist = userRepository.findById(id);
        if (exist == null) {
            throw BizException.notFound("用户不存在");
        }
        String rawPwd = str(body.get("password"));
        String pwdHash = (rawPwd == null || rawPwd.isBlank()) ? null : encoder.encode(rawPwd);
        userRepository.update(id, realName.trim(), roleCode, branchId, status, pwdHash);
        logService.success("USER", "UPDATE", String.valueOf(exist.get("username")), "修改用户 " + realName);
        return userRepository.findById(id);
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }
}
