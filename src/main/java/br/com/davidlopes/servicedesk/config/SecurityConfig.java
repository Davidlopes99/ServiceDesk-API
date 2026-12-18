package br.com.davidlopes.servicedesk.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import br.com.davidlopes.servicedesk.identity.AccountDetailsService;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems.Kind;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfig {

    private static final String AUTH = "/api/v1/auth";
    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher REGISTER = PATHS.matcher(HttpMethod.POST, AUTH + "/register");
    private static final RequestMatcher LOGIN = PATHS.matcher(HttpMethod.POST, AUTH + "/login");
    private static final RequestMatcher LOGOUT = PATHS.matcher(HttpMethod.POST, AUTH + "/logout");

    @Bean
    AuthenticationManager authenticationManager(AccountDetailsService accounts, PasswordEncoder passwords) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(accounts);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, AuthenticationManager authenticationManager,
            ApiProblems problems, Validator validator) throws Exception {
        return http
                .authenticationManager(authenticationManager)
                .authorizeHttpRequests(access -> access
                        .requestMatchers(REGISTER, LOGIN, PATHS.matcher(HttpMethod.GET, AUTH + "/csrf")).permitAll()
                        .requestMatchers(PATHS.matcher(HttpMethod.POST, "/api/v1/demo/start")).permitAll()
                        .requestMatchers("/api/v1/administration/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .requestCache(cache -> cache.disable())
                .csrf(csrf -> csrf.csrfTokenRepository(new HttpSessionCsrfTokenRepository()))
                .sessionManagement(session -> session.sessionFixation(fixation -> fixation.changeSessionId()))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) ->
                                problems.write(request, response, Kind.AUTHENTICATION_REQUIRED))
                        .accessDeniedHandler((request, response, failure) ->
                                problems.write(request, response, deniedKind(request, failure))))
                .formLogin(form -> form.loginPage(AUTH + "/login").loginProcessingUrl(AUTH + "/login")
                        .usernameParameter("email")
                        .successHandler((request, response, authentication) -> response.setStatus(204))
                        .failureHandler((request, response, failure) -> problems.write(request, response,
                                failure instanceof AuthenticationServiceException
                                        ? Kind.INTERNAL_ERROR : Kind.INVALID_CREDENTIALS)))
                .logout(logout -> logout
                        .logoutRequestMatcher(request -> LOGOUT.matches(request) && authenticated())
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
                .addFilterBefore(new LoginInputFilter(problems, validator), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static Kind deniedKind(HttpServletRequest request, Exception error) {
        if (error instanceof CsrfException) {
            // CSRF runs before URL authorization. Keep the contract for protected API writes.
            if (!authenticated() && request.getServletPath().startsWith("/api/")
                    && !REGISTER.matches(request) && !LOGIN.matches(request)) {
                return Kind.AUTHENTICATION_REQUIRED;
            }
            return Kind.INVALID_CSRF_TOKEN;
        }
        return Kind.ACCESS_DENIED;
    }

    private static boolean authenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    private record LoginFields(@NotBlank @Email @Size(max = 254) String email, @NotBlank String password) {
    }

    private static class LoginInputFilter extends OncePerRequestFilter {
        private final ApiProblems problems;
        private final Validator validator;

        LoginInputFilter(ApiProblems problems, Validator validator) {
            this.problems = problems;
            this.validator = validator;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return !LOGIN.matches(request);
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (!formContent(request.getContentType())) {
                problems.write(request, response, Kind.UNSUPPORTED_MEDIA_TYPE);
                return;
            }
            if (!formValid(request)) {
                problems.write(request, response, Kind.VALIDATION_ERROR);
                return;
            }
            chain.doFilter(request, response);
        }

        private boolean formValid(HttpServletRequest request) {
            if (request.getQueryString() != null
                    || !request.getParameterMap().keySet().equals(Set.of("email", "password"))
                    || request.getParameterValues("email").length != 1
                    || request.getParameterValues("password").length != 1) {
                return false;
            }
            LoginFields fields = new LoginFields(request.getParameter("email").strip(), request.getParameter("password"));
            return fields.password().getBytes(StandardCharsets.UTF_8).length <= 72
                    && validator.validate(fields).isEmpty();
        }

        private boolean formContent(String contentType) {
            if (contentType == null) {
                return false;
            }
            try {
                return MediaType.APPLICATION_FORM_URLENCODED.equalsTypeAndSubtype(MediaType.parseMediaType(contentType));
            } catch (IllegalArgumentException invalidType) {
                return false;
            }
        }
    }
}
