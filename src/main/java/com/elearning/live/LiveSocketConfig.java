package com.elearning.live;

import org.apache.tomcat.websocket.server.WsSci;
import org.springframework.boot.tomcat.TomcatContextCustomizer;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.websocket.DeploymentException;
import jakarta.websocket.server.ServerContainer;
import jakarta.websocket.server.ServerEndpointConfig;

/** Turns on Tomcat's WebSocket support and registers the live-class endpoint at /live/ws. */
@Configuration
public class LiveSocketConfig {

    @Bean
    TomcatContextCustomizer liveWebSocketSupport() {
        return context -> context.addServletContainerInitializer(new WsSci(), null);
    }

    @Bean
    ServletContextInitializer liveEndpointRegistration(LiveHub hub, LiveService service) {
        return servletContext -> servletContext.addListener(new ServletContextListener() {
            @Override
            public void contextInitialized(ServletContextEvent sce) {
                ServerContainer container = (ServerContainer) sce.getServletContext().getAttribute(ServerContainer.class.getName());
                if (container == null) return;
                ServerEndpointConfig cfg = ServerEndpointConfig.Builder.create(LiveEndpoint.class, "/live/ws")
                        .configurator(new ServerEndpointConfig.Configurator() {
                            @Override
                            public <T> T getEndpointInstance(Class<T> type) {
                                return type.cast(new LiveEndpoint(hub, service));
                            }

                            @Override
                            public boolean checkOrigin(String originHeaderValue) {
                                return true;   // access is controlled by the signed ticket
                            }
                        }).build();
                try {
                    container.addEndpoint(cfg);
                } catch (DeploymentException e) {
                    throw new IllegalStateException("Could not register the live-class WebSocket", e);
                }
            }
        });
    }
}
