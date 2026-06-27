package com.memfs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the In-Memory File Storage System.
 *
 * <p>Bootstraps the Spring context, enables scheduling for lock expiry cleanup,
 * and wires configuration properties from {@code application.yml}.
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties
public class MemfsApplication {

    public static void main(String[] args) {
        SpringApplication.run(MemfsApplication.class, args);
    }
}
