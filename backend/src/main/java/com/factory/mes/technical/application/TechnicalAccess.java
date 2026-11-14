package com.factory.mes.technical.application;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Component;

@Component
public class TechnicalAccess {
    public long workshop() { return ((Number)StpUtil.getSession().get("workshopId")).longValue(); }
    public long actor() { return StpUtil.getLoginIdAsLong(); }
}
