package com.datamap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * DataMap Spring Boot Application entry point.
 */
@SpringBootApplication
@EnableScheduling
public class DatamapApplication {

    public static void main(String[] args) {
        SpringApplication.run(DatamapApplication.class, args);
    }
}
