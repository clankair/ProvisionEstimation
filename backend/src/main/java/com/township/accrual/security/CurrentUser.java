package com.township.accrual.security;

/**
 * 登录用户上下文（请求级）。
 */
public record CurrentUser(Long id, String username, String realName, String roleCode, Long branchId, String dataScope) {

    public boolean isSysAdmin() {
        return "SYS_ADMIN".equals(roleCode);
    }

    public boolean isCityAdmin() {
        return "CITY_ADMIN".equals(roleCode);
    }

    public boolean isBranchUser() {
        return "BRANCH_USER".equals(roleCode);
    }

    /** 全部单位范围（市公司管理员 / 系统管理员） */
    public boolean isAllScope() {
        return isSysAdmin() || isCityAdmin();
    }
}
