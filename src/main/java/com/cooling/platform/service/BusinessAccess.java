package com.cooling.platform.service;

import com.cooling.platform.common.exception.BusinessException;
import com.cooling.platform.security.CurrentUser;

/** Business permission decisions shared by service writes and response flags. */
public final class BusinessAccess {

    private BusinessAccess() {
    }

    public static boolean canManage(Long creatorId) {
        return canManage(CurrentUser.optional(), creatorId);
    }

    public static CurrentUser requireManager(Long creatorId) {
        CurrentUser user = CurrentUser.require();
        if (!canManage(user, creatorId)) {
            throw new BusinessException(403, "无权操作该对象");
        }
        return user;
    }

    public static CurrentUser requireWriter() {
        CurrentUser user = CurrentUser.require();
        if (!user.isAdmin() && !user.isOperator()) {
            throw new BusinessException(403, "当前角色仅可查看业务数据");
        }
        return user;
    }

    public static void requireAdmin() {
        if (!CurrentUser.require().isAdmin()) {
            throw new BusinessException(403, "仅管理员可以执行此操作");
        }
    }

    private static boolean canManage(CurrentUser user, Long creatorId) {
        return user != null && (user.isAdmin() || (user.isOperator() && user.getId().equals(creatorId)));
    }
}
