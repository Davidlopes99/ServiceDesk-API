package br.com.davidlopes.servicedesk.identity;

import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Parameter;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final RegistrationService registration;

    AuthController(RegistrationService registration) {
        this.registration = registration;
    }

    @PostMapping(value = "/register", consumes = "application/json")
    ResponseEntity<UserResponse> register(@Valid @RequestBody RegistrationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(registration.register(request));
    }

    @GetMapping("/me")
    ResponseEntity<UserResponse> me(@AuthenticationPrincipal AccountPrincipal account) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new UserResponse(account.id(), account.displayName(), account.role()));
    }

    @GetMapping("/csrf")
    ResponseEntity<CsrfResponse> csrf(@Parameter(hidden = true) CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new CsrfResponse(token.getHeaderName(), token.getToken()));
    }

    record CsrfResponse(String headerName, String token) {
    }
}
