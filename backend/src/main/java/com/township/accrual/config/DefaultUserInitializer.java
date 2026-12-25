package com.township.accrual.config;

import com.township.accrual.repository.BaseDataRepository;
import com.township.accrual.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 首次启动时若 sys_user 为空，则初始化演示账号。
 * 初始密码由配置项 accrual.auth.default-password 提供（环境变量 ACCRUAL_DEFAULT_PASSWORD 注入），
 * BCrypt 存储，仓库内不保存任何明文口令。仅创建账号，不写入任何真实业务数据。
 */
@Component
@Profile("!test")
public class DefaultUserInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DefaultUserInitializer.class);

    private final UserRepository userRepository;
    private final BaseDataRepository baseDataRepository;
    private final BCryptPasswordEncoder encoder;
    private final String defaultPassword;

    public DefaultUserInitializer(UserRepository userRepository, BaseDataRepository baseDataRepository,
                                  BCryptPasswordEncoder encoder,
                                  @Value("${accrual.auth.default-password:change_me}") String defaultPassword) {
        this.userRepository = userRepository;
        this.baseDataRepository = baseDataRepository;
        this.encoder = encoder;
        this.defaultPassword = defaultPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }
        if ("change_me".equals(defaultPassword)) {
            log.warn("未设置环境变量 ACCRUAL_DEFAULT_PASSWORD，演示账号初始密码为默认占位值，请在首次登录后立即修改");
        }
        String hash = encoder.encode(defaultPassword);
        userRepository.insert("admin", hash, "示例管理员", "SYS_ADMIN", null, 1);
        userRepository.insert("city", hash, "示例市管", "CITY_ADMIN", null, 1);
        userRepository.insert("bf01", hash, "示例负责人01", "BRANCH_USER",
                baseDataRepository.branchIdByCode("BF01"), 1);
        userRepository.insert("bf03", hash, "示例负责人03", "BRANCH_USER",
                baseDataRepository.branchIdByCode("BF03"), 1);
        log.info("已初始化默认演示账号：admin / city / bf01 / bf03（初始密码取自配置，未在日志中输出）");
    }
}
