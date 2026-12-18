package br.com.davidlopes.servicedesk.demo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import br.com.davidlopes.servicedesk.identity.AccountDetailsService;
import br.com.davidlopes.servicedesk.identity.Role;
import br.com.davidlopes.servicedesk.identity.UserResponse;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Profile("workspace-demo")
@RestController
@RequestMapping("/api/v1/demo")
class WorkspaceController {
    private final Workspaces spaces;
    private final AccountDetailsService accounts;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final HttpSessionCsrfTokenRepository csrf = new HttpSessionCsrfTokenRepository();

    WorkspaceController(Workspaces spaces, AccountDetailsService accounts) {
        this.spaces = spaces;
        this.accounts = accounts;
    }

    @PostMapping("/start")
    ResponseEntity<UserResponse> start(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var session = request.getSession();
        if (spaces.get(session) != null) throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
        var workspace = spaces.start(session, request.getRemoteAddr(), null);
        try (var ignored = WorkspaceScope.enter(workspace.schema)) {
            return authenticate(Role.REQUESTER, request, response);
        }
    }

    @PostMapping("/reset")
    ResponseEntity<UserResponse> reset(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var session = request.getSession(false);
        var previous = spaces.get(session);
        if (previous == null) throw new ApiProblems.Failure(ApiProblems.Kind.AUTHENTICATION_REQUIRED);
        var workspace = spaces.start(session, request.getRemoteAddr(), previous);
        try (var ignored = WorkspaceScope.enter(workspace.schema)) {
            return authenticate(Role.REQUESTER, request, response);
        }
    }

    @PostMapping("/role")
    ResponseEntity<UserResponse> role(@Valid @RequestBody RoleChoice choice,
            HttpServletRequest request, HttpServletResponse response) {
        if (!WorkspaceScope.active()) throw new ApiProblems.Failure(ApiProblems.Kind.AUTHENTICATION_REQUIRED);
        return authenticate(choice.role(), request, response);
    }

    private ResponseEntity<UserResponse> authenticate(Role role, HttpServletRequest request, HttpServletResponse response) {
        String name = switch (role) {
            case REQUESTER -> "requester";
            case TECHNICIAN -> "technician";
            case ADMIN -> "admin";
        };
        var account = accounts.loadUserByUsername(name + "@workspace.invalid");
        account.eraseCredentials();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities()));
        request.changeSessionId();
        csrf.saveToken(null, request, response);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new UserResponse(account.id(), account.displayName(), account.role()));
    }

    record RoleChoice(@NotNull Role role) {}
}
