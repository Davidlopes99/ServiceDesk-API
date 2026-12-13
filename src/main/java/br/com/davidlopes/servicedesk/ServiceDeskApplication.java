package br.com.davidlopes.servicedesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
public class ServiceDeskApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(ServiceDeskApplication.class, args);
        if (context.getEnvironment().matchesProfiles("provision-user")) {
            context.close();
        }
    }
}
