package com.baiwei.ws;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Pushes lightweight room events; clients re-fetch GET /rooms/{id} for authoritative data. */
@Component
public class RoomEventPusher {
    private final Map<Long, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();

    public void register(Long roomId, WebSocketSession session) {
        sessions.computeIfAbsent(roomId, k -> ConcurrentHashMap.newKeySet()).add(session);
    }

    public void unregister(Long roomId, WebSocketSession session) {
        Set<WebSocketSession> set = sessions.get(roomId);
        if (set != null) set.remove(session);
    }

    public void push(Long roomId, String type) {
        if (roomId == null) return;
        Set<WebSocketSession> set = sessions.get(roomId);
        if (set == null || set.isEmpty()) return;
        String payload = "{\"type\":\"" + type + "\",\"roomId\":" + roomId
                + ",\"ts\":" + System.currentTimeMillis() + "}";
        for (WebSocketSession s : set) {
            try {
                if (s.isOpen()) {
                    synchronized (s) { s.sendMessage(new TextMessage(payload)); }
                }
            } catch (Exception ignored) {
                // dead session cleaned up on close
            }
        }
    }
}
