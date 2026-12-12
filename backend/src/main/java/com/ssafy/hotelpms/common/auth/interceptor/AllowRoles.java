package com.ssafy.hotelpms.common.auth.interceptor;

import com.ssafy.hotelpms.common.auth.domain.Role;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface AllowRoles {

    Role[] value();
}
