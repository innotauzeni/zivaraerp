package com.elearning.live;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.elearning.tenant.Tenant;
import com.elearning.tenant.TenantContext;
import com.elearning.tenant.TenantRegistry;

import jakarta.websocket.Session;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The live classroom, in memory: who is in each class, what is on the whiteboard (a snapshot plus the drawing steps
 * since), chat, questions and raised hands, and who may speak or draw. It also relays WebRTC signalling for audio/video.
 */
@Component
public class LiveHub {
    private static final Logger log = LoggerFactory.getLogger(LiveHub.class);
    private static final int MAX_OPS = 20000;
    private static final int MAX_CHAT = 300;

    private final LiveService service;
    private final TenantRegistry tenants;
    private final JsonMapper json;
    private final Map<String, Room> rooms = new ConcurrentHashMap<>();

    public LiveHub(LiveService service, TenantRegistry tenants, JsonMapper json) {
        this.service = service;
        this.tenants = tenants;
        this.json = json;
        service.attach(this);
    }

    static final class Participant {
        final String id = UUID.randomUUID().toString().substring(0, 8);
        final Session ws;
        final long userId;
        final String name;
        final String role;
        final long joinedAt = Instant.now().toEpochMilli();
        volatile boolean hand;
        volatile long handAt;
        volatile boolean mic;
        volatile boolean board;
        volatile boolean camera;
        volatile List<String> tools = List.of();
        volatile long attendanceId;

        Participant(Session ws, long userId, String name, String role) {
            this.ws = ws;
            this.userId = userId;
            this.name = name;
            this.role = role;
        }

        boolean host() { return role.equals("HOST") || role.equals("COHOST"); }
    }

    static final class Room {
        final String key;
        final long sessionId;
        final String tenant;
        final Map<String, Participant> people = new ConcurrentHashMap<>();
        final List<String> ops = new CopyOnWriteArrayList<>();
        volatile String snapshot;
        final List<ObjectNode> chat = new CopyOnWriteArrayList<>();
        final List<ObjectNode> questions = new CopyOnWriteArrayList<>();
        final AtomicLong seq = new AtomicLong();
        volatile boolean chatOpen = true;

        Room(String key, long sessionId, String tenant) {
            this.key = key;
            this.sessionId = sessionId;
            this.tenant = tenant;
        }
    }

    // ------------------------------------------------------------------ connection lifecycle
    Participant join(Session ws, LiveService.Pass pass) {
        String key = pass.tenant() + ":" + pass.sessionId();
        Room room = rooms.computeIfAbsent(key, k -> new Room(k, pass.sessionId(), pass.tenant()));
        Participant p = new Participant(ws, pass.userId(), pass.name(), pass.role());
        if (p.host()) { p.mic = true; p.board = true; p.camera = true; }
        room.people.put(p.id, p);
        ws.getUserProperties().put("room", key);
        ws.getUserProperties().put("pid", p.id);
        inTenant(room, () -> p.attendanceId = service.joined(room.sessionId, p.userId));

        ObjectNode welcome = msg("welcome");
        welcome.set("you", you(p));
        welcome.set("people", people(room));
        welcome.put("snapshot", room.snapshot);
        ArrayNode ops = welcome.putArray("ops");
        for (String op : room.ops) ops.add(json.readTree(op));
        ArrayNode chat = welcome.putArray("chat");
        room.chat.forEach(chat::add);
        ArrayNode qs = welcome.putArray("questions");
        room.questions.forEach(qs::add);
        welcome.put("chatOpen", room.chatOpen);
        send(p, welcome);
        broadcastPeople(room);
        ObjectNode j = msg("joined");
        j.put("id", p.id);
        j.put("name", p.name);
        j.put("role", p.role);
        broadcast(room, j, p.id);
        return p;
    }

    void leave(Session ws) {
        Room room = rooms.get((String) ws.getUserProperties().get("room"));
        if (room == null) return;
        Participant p = room.people.remove((String) ws.getUserProperties().get("pid"));
        if (p == null) return;
        inTenant(room, () -> service.left(p.attendanceId));
        ObjectNode l = msg("left");
        l.put("id", p.id);
        broadcast(room, l, null);
        broadcastPeople(room);
        if (room.people.isEmpty()) {
            // keep the board for a while so a teacher who drops can come back to it
            Thread.ofVirtual().start(() -> {
                try { Thread.sleep(15 * 60_000); } catch (InterruptedException ignored) { }
                if (room.people.isEmpty()) rooms.remove(room.key, room);
            });
        }
    }

    // ------------------------------------------------------------------ messages
    void onMessage(Session ws, String text) {
        Room room = rooms.get((String) ws.getUserProperties().get("room"));
        if (room == null) return;
        Participant p = room.people.get((String) ws.getUserProperties().get("pid"));
        if (p == null) return;
        JsonNode m;
        try { m = json.readTree(text); } catch (RuntimeException e) { return; }
        String t = m.path("t").asString("");
        switch (t) {
            case "board" -> {
                if (!p.host() && !p.board) return;
                JsonNode op = m.path("op");
                String tool = op.path("tool").asString("");
                if (!p.host() && !tool.isEmpty() && !p.tools.isEmpty() && !p.tools.contains(tool)) return;
                ObjectNode out = msg("board");
                out.set("op", op);
                out.put("from", p.id);
                String stored = json.writeValueAsString(op);
                if (!op.path("live").asBoolean(false)) {
                    room.ops.add(stored);
                    if (room.ops.size() > MAX_OPS) room.ops.subList(0, room.ops.size() - MAX_OPS).clear();
                }
                broadcast(room, out, p.id);
            }
            case "snapshot" -> {
                if (!p.host()) return;
                room.snapshot = m.path("data").asString(null);
                room.ops.clear();
            }
            case "laser", "cursor" -> {
                if (!p.host() && !p.board) return;
                ObjectNode out = (ObjectNode) m.deepCopy();
                out.put("from", p.id);
                out.put("name", p.name);
                broadcast(room, out, p.id);
            }
            case "chat" -> {
                String body = clip(m.path("text").asString(""), 1000);
                if (body.isBlank() || (!room.chatOpen && !p.host())) return;
                ObjectNode c = msg("chat");
                c.put("id", room.seq.incrementAndGet());
                c.put("from", p.id);
                c.put("name", p.name);
                c.put("host", p.host());
                c.put("text", body);
                c.put("at", Instant.now().toEpochMilli());
                room.chat.add(c);
                if (room.chat.size() > MAX_CHAT) room.chat.remove(0);
                inTenant(room, () -> service.saveMessage(room.sessionId, p.userId, p.name, "CHAT", body));
                broadcast(room, c, null);
            }
            case "ask" -> {
                String body = clip(m.path("text").asString(""), 1000);
                if (body.isBlank()) return;
                ObjectNode q = json.createObjectNode();
                q.put("id", room.seq.incrementAndGet());
                q.put("from", p.id);
                q.put("name", p.name);
                q.put("text", body);
                q.put("answered", false);
                q.put("votes", 0);
                q.put("at", Instant.now().toEpochMilli());
                room.questions.add(q);
                inTenant(room, () -> service.saveMessage(room.sessionId, p.userId, p.name, "QUESTION", body));
                broadcastQuestions(room);
            }
            case "upvote" -> {
                long id = m.path("id").asLong();
                room.questions.stream().filter(q -> q.path("id").asLong() == id).findFirst().ifPresent(q -> q.put("votes", q.path("votes").asInt() + 1));
                broadcastQuestions(room);
            }
            case "answered" -> {
                if (!p.host()) return;
                long id = m.path("id").asLong();
                room.questions.stream().filter(q -> q.path("id").asLong() == id).findFirst().ifPresent(q -> q.put("answered", !q.path("answered").asBoolean()));
                broadcastQuestions(room);
            }
            case "hand" -> {
                p.hand = m.path("up").asBoolean();
                p.handAt = p.hand ? Instant.now().toEpochMilli() : 0;
                broadcastPeople(room);
                if (p.hand) {
                    ObjectNode h = msg("hand");
                    h.put("id", p.id);
                    h.put("name", p.name);
                    room.people.values().stream().filter(Participant::host).forEach(x -> send(x, h));
                }
            }
            case "perm" -> {
                if (!p.host()) return;
                Participant target = room.people.get(m.path("id").asString(""));
                if (target == null || target.host()) return;
                if (m.has("mic")) target.mic = m.path("mic").asBoolean();
                if (m.has("camera")) target.camera = m.path("camera").asBoolean();
                if (m.has("board")) target.board = m.path("board").asBoolean();
                if (m.has("tools")) {
                    List<String> tools = new ArrayList<>();
                    m.path("tools").forEach(x -> tools.add(x.asString()));
                    target.tools = List.copyOf(tools);
                }
                if (target.mic || target.board) { target.hand = false; target.handAt = 0; }
                ObjectNode y = msg("you");
                y.set("you", you(target));
                send(target, y);
                broadcastPeople(room);
            }
            case "lower-all" -> {
                if (!p.host()) return;
                room.people.values().forEach(x -> { x.hand = false; x.handAt = 0; });
                broadcastPeople(room);
            }
            case "mute-all" -> {
                if (!p.host()) return;
                for (Participant x : room.people.values()) {
                    if (x.host()) continue;
                    x.mic = false;
                    x.camera = false;
                    ObjectNode y = msg("you");
                    y.set("you", you(x));
                    send(x, y);
                }
                broadcastPeople(room);
            }
            case "chat-open" -> {
                if (!p.host()) return;
                room.chatOpen = m.path("open").asBoolean(true);
                ObjectNode c = msg("chat-open");
                c.put("open", room.chatOpen);
                broadcast(room, c, null);
            }
            case "kick" -> {
                if (!p.host()) return;
                Participant target = room.people.get(m.path("id").asString(""));
                if (target == null || target.host()) return;
                send(target, msg("kicked"));
                try { target.ws.close(); } catch (IOException ignored) { }
            }
            case "end" -> {
                if (!p.host()) return;
                inTenant(room, () -> service.markEnded(room.sessionId));
                endRoom(room.tenant, room.sessionId);
            }
            case "rtc" -> {
                Participant target = room.people.get(m.path("to").asString(""));
                if (target == null) return;
                ObjectNode out = msg("rtc");
                out.put("from", p.id);
                out.set("data", m.path("data"));
                send(target, out);
            }
            case "ping" -> send(p, msg("pong"));
            default -> { }
        }
    }

    /** Closes a class for everyone (teacher pressed End, or ended it from the list). */
    public void endRoom(String tenant, long sessionId) {
        Room room = rooms.remove(tenant + ":" + sessionId);
        if (room == null) return;
        ObjectNode e = msg("ended");
        for (Participant x : room.people.values()) {
            send(x, e);
            try { x.ws.close(); } catch (IOException ignored) { }
        }
    }

    public int online(String tenant, long sessionId) {
        Room r = rooms.get(tenant + ":" + sessionId);
        return r == null ? 0 : r.people.size();
    }

    // ------------------------------------------------------------------ helpers
    private ObjectNode you(Participant p) {
        ObjectNode y = json.createObjectNode();
        y.put("id", p.id);
        y.put("userId", p.userId);
        y.put("name", p.name);
        y.put("role", p.role);
        y.put("mic", p.mic);
        y.put("camera", p.camera);
        y.put("board", p.board);
        ArrayNode tools = y.putArray("tools");
        p.tools.forEach(tools::add);
        return y;
    }

    private ArrayNode people(Room room) {
        ArrayNode a = json.createArrayNode();
        room.people.values().stream().sorted((x, y) -> {
            if (x.host() != y.host()) return x.host() ? -1 : 1;
            if (x.hand != y.hand) return x.hand ? -1 : 1;
            if (x.hand) return Long.compare(x.handAt, y.handAt);
            return x.name.compareToIgnoreCase(y.name);
        }).forEach(p -> {
            ObjectNode o = you(p);
            o.put("hand", p.hand);
            o.put("joinedAt", p.joinedAt);
            a.add(o);
        });
        return a;
    }

    private void broadcastPeople(Room room) {
        ObjectNode m = msg("people");
        m.set("people", people(room));
        broadcast(room, m, null);
    }

    private void broadcastQuestions(Room room) {
        ObjectNode m = msg("questions");
        ArrayNode qs = m.putArray("questions");
        room.questions.forEach(qs::add);
        broadcast(room, m, null);
    }

    private void broadcast(Room room, ObjectNode m, String except) {
        String text = json.writeValueAsString(m);
        for (Participant x : room.people.values()) if (!x.id.equals(except)) sendRaw(x, text);
    }

    private void send(Participant p, ObjectNode m) {
        sendRaw(p, json.writeValueAsString(m));
    }

    private void sendRaw(Participant p, String text) {
        if (!p.ws.isOpen()) return;
        synchronized (p.ws) {
            try {
                p.ws.getBasicRemote().sendText(text);
            } catch (IOException | IllegalStateException e) {
                log.debug("Live send to {} failed: {}", p.name, e.getMessage());
            }
        }
    }

    private ObjectNode msg(String type) {
        ObjectNode m = json.createObjectNode();
        m.put("t", type);
        return m;
    }

    private void inTenant(Room room, Runnable r) {
        Tenant t = tenants.byCode(room.tenant);
        if (t == null) return;
        try {
            TenantContext.run(t, r);
        } catch (RuntimeException e) {
            log.warn("Live room {} could not save: {}", room.key, e.getMessage());
        }
    }

    private static String clip(String s, int max) {
        String v = s.strip();
        return v.length() <= max ? v : v.substring(0, max);
    }

    Collection<Room> rooms() {
        return rooms.values();
    }
}
