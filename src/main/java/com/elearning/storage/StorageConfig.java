package com.elearning.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    /** Serves locally stored files; only active with app.storage.type=local. */
    @Configuration
    @ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = "local", matchIfMissing = true)
    static class LocalFileServing implements WebMvcConfigurer {
        private final LocalStorageService storage;

        LocalFileServing(LocalStorageService storage) {
            this.storage = storage;
        }

        @Override
        public void addResourceHandlers(ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/files/**")
                    .addResourceLocations(storage.root().toUri().toString());
        }
    }
}
