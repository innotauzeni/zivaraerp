package com.elearning.live;

import java.io.IOException;
import java.util.List;

import jakarta.websocket.CloseReason;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.MessageHandler;
import jakarta.websocket.Session;

/** One browser connection to a live class (ws://…/live/ws?ticket=…). */
public class LiveEndpoint extends Endpoint {
    private final LiveHub hub;
    private final LiveService service;

    public LiveEndpoint(LiveHub hub, LiveService service) {
        this.hub = hub;
        this.service = service;
    }

    @Override
    public void onOpen(Session session, EndpointConfig config) {
        List<String> t = session.getRequestParameterMap().get("ticket");
        LiveService.Pass pass = t == null || t.isEmpty() ? null : service.verify(t.get(0));
        if (pass == null) {
            try { session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "Invalid or expired ticket")); } catch (IOException ignored) { }
            return;
        }
        session.setMaxTextMessageBufferSize(8 * 1024 * 1024);
        session.setMaxIdleTimeout(10 * 60_000);
        hub.join(session, pass);
        session.addMessageHandler(new MessageHandler.Whole<String>() {
            @Override
            public void onMessage(String text) {
                hub.onMessage(session, text);
            }
        });
    }

    @Override
    public void onClose(Session session, CloseReason reason) {
        hub.leave(session);
    }

    @Override
    public void onError(Session session, Throwable error) {
        hub.leave(session);
    }
}
