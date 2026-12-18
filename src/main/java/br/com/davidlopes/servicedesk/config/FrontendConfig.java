package br.com.davidlopes.servicedesk.config;

import java.util.concurrent.TimeUnit;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Hidden
@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class FrontendConfig implements WebMvcConfigurer {
    private static final String ROOT = "static/servicedesk/";
    private final Environment environment;

    FrontendConfig(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/ui-assets/**")
                .addResourceLocations("classpath:/" + ROOT + "ui-assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());
    }

    @GetMapping(value = {"/", "/login", "/register", "/tickets", "/tickets/new", "/tickets/{ticketId}"},
            produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<Resource> application() {
        var index = new ClassPathResource(ROOT + "index.html");
        if (!index.exists()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noCache())
                .contentType(MediaType.TEXT_HTML).body(index);
    }

    @GetMapping(value = "/app-config.json", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Settings> appSettings() {
        boolean workspace = environment.acceptsProfiles(Profiles.of("workspace-demo"));
        boolean demo = workspace || environment.acceptsProfiles(Profiles.of("local & demo-local & !public-demo"));
        boolean registration = environment.getProperty("servicedesk.registration.enabled", Boolean.class, false);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Settings(registration && !workspace, demo, workspace));
    }

    record Settings(boolean registrationEnabled, boolean demo, boolean workspace) {}
}
