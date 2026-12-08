package br.com.wedding.api.admin;

import java.time.Duration;

import br.com.wedding.api.admin.dto.CsrfResponse;
import br.com.wedding.api.admin.dto.SessionResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AdminSessionController {
    private static final int ANONYMOUS_SESSION_SECONDS = (int) Duration.ofMinutes(15).toSeconds();

    @GetMapping("/csrf")
    public ResponseEntity<CsrfResponse> csrf(CsrfToken token, Authentication authentication, HttpServletRequest request) {
        var body = new CsrfResponse(token.getHeaderName(), token.getToken());
        var session = request.getSession(false);
        if (authentication == null && session != null) {
            session.setMaxInactiveInterval(ANONYMOUS_SESSION_SECONDS);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(body);
    }

    @GetMapping("/me")
    public ResponseEntity<SessionResponse> me(Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SessionResponse(authentication.getName(), "ADMIN"));
    }

}
