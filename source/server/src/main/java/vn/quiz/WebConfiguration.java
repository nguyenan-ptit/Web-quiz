package vn.quiz;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocket
public class WebConfiguration implements WebSocketConfigurer {

  final RoomSocket socket;
  final String[] origins;

  WebConfiguration(RoomSocket socket, @Value("${quiz.origins}") String origins) {
    this.socket = socket;
    this.origins = origins.split(",");
  }

  // Nhận cả mẫu như http://192.168.*:5173 để điện thoại trong LAN quét QR vào phòng được.
  public void registerWebSocketHandlers(WebSocketHandlerRegistry r) {
    r.addHandler(socket, "/ws").setAllowedOriginPatterns(origins);
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http) throws Exception {
    return http
      .csrf(c -> c.disable())
      .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .authorizeHttpRequests(c ->
        c
          .requestMatchers(
            "/ws",
            "/api/auth/guest",
            "/api/auth/login",
            "/api/auth/me",
            "/api/auth/register",
            "/api/auth/logout",
            "/api/shared/**",
            "/api/quiz-sets",
            "/api/quiz-sets/**",
            "/api/questions/**",
            "/api/games",
            "/api/games/**"
          )
          .permitAll()
          .anyRequest()
          .denyAll()
      )
      .build();
  }
}
