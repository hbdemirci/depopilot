package com.depopilot.server.support;

import com.depopilot.server.security.Role;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.test.context.support.WithSecurityContext;

/**
 * MockMvc isteklerini, doğrulanmış bir JWT'si varmış gibi verilen rolle çalıştırır (imza doğrulaması atlanır).
 * İmza, süre ve 401 davranışı gerçek token'larla {@code AuthApiTest} ve {@code RestAccessMatrixTest}'te test edilir.
 */
@Documented
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@WithSecurityContext(factory = WithJwtUserSecurityContextFactory.class)
public @interface WithJwtUser {

    Role value() default Role.MANAGER;

    String username() default "test-mudur";

    /** Yalnızca CUSTOMER rolünde kullanılır. */
    long customerId() default 0;
}
