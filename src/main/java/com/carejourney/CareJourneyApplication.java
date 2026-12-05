package com.carejourney;

import com.carejourney.config.GeoapifyProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Main entry point for the CareJourney India Spring Boot application.
 * Enables component scanning across com.carejourney.* and scheduled tasks.
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(GeoapifyProperties.class)
public class CareJourneyApplication {

    public static void main(String[] args) {
        SpringApplication.run(CareJourneyApplication.class, args);
    }
}
