package com.elearning.storage;

import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    /** Serves locally stored files; only active with app.storage.type=local. */
    @Configuration
    @ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = "local", matchIfMissing = true)
    static class LocalFileServing implements WebMvcConfigurer {
        private final java.nio.file.Path root;

        LocalFileServing(StorageProperties props) {
            this.root = java.nio.file.Path.of(props.dir() == null ? "uploads" : props.dir()).toAbsolutePath().normalize();
        }

        @Override
        public void addResourceHandlers(ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/files/**")
                    .addResourceLocations(root.toUri().toString());
        }

        /** Browsers only load subtitle tracks served as text/vtt, which the default type table does not know. */
        @EventListener
        public void fileTypes(ContextRefreshedEvent event) {
            event.getApplicationContext().getBeansOfType(SimpleUrlHandlerMapping.class).values().forEach(mapping ->
                    mapping.getUrlMap().values().forEach(h -> {
                        if (h instanceof ResourceHttpRequestHandler r) {
                            r.setMediaTypes(Map.of("vtt", MediaType.parseMediaType("text/vtt")));
                        }
                    }));
        }
    }
}
