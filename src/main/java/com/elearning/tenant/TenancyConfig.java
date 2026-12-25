package com.elearning.tenant;

import javax.sql.DataSource;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TenancyConfig {

    /** Wraps the application's connection pool so connections follow the current tenant. */
    @Bean
    static BeanPostProcessor tenantDataSourceWrapper() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if ("dataSource".equals(name) && bean instanceof DataSource ds && !(bean instanceof TenantDataSource)) {
                    return new TenantDataSource(ds);
                }
                return bean;
            }
        };
    }
}
