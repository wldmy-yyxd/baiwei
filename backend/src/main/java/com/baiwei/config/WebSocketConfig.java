package com.baiwei.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.entity.RoomMember;
import com.baiwei.mapper.RoomMemberMapper;
import com.baiwei.ws.RoomEventPusher;
import io.jsonwebtoken.Claims;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final JwtUtil jwt;
    private final TokenBlacklist blacklist;
    private final RoomMemberMapper memberMapper;
    private final RoomEventPusher pusher;

    public WebSocketConfig(JwtUtil jwt, TokenBlacklist blacklist, RoomMemberMapper memberMapper, RoomEventPusher pusher) {
        this.jwt = jwt; this.blacklist = blacklist; this.memberMapper = memberMapper; this.pusher = pusher;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(new RoomHandler(pusher), "/ws/rooms/{roomId}")
                .addInterceptors(new AuthInterceptor())
                .setAllowedOriginPatterns("*");
    }

    class AuthInterceptor implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                       WebSocketHandler handler, Map<String, Object> attributes) {
            try {
                String path = request.getURI().getPath();
                Long roomId = Long.valueOf(path.substring(path.lastIndexOf('/') + 1));
                String token = UriComponentsBuilder.fromUri(request.getURI()).build()
                        .getQueryParams().getFirst("token");
                if (token == null || blacklist.isRevoked(token)) return false;
                Claims claims = jwt.parse(token);
                if (claims == null) return false;
                Long userId = Long.valueOf(claims.getSubject());
                Long count = memberMapper.selectCount(new LambdaQueryWrapper<RoomMember>()
                        .eq(RoomMember::getRoomId, roomId).eq(RoomMember::getUserId, userId)
                        .eq(RoomMember::getStatus, "ACTIVE"));
                if (count == null || count == 0) return false;
                attributes.put("roomId", roomId);
                attributes.put("userId", userId);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Exception exception) {}
    }

    static class RoomHandler extends TextWebSocketHandler {
        private final RoomEventPusher pusher;
        RoomHandler(RoomEventPusher pusher) { this.pusher = pusher; }

        @Override
        public void afterConnectionEstablished(org.springframework.web.socket.WebSocketSession session) {
            pusher.register((Long) session.getAttributes().get("roomId"), session);
        }

        @Override
        public void afterConnectionClosed(org.springframework.web.socket.WebSocketSession session, CloseStatus status) {
            pusher.unregister((Long) session.getAttributes().get("roomId"), session);
        }
    }
}
