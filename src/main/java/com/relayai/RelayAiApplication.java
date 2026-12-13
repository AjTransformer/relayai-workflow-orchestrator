package com.relayai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RelayAiApplication {
    public static void main(String[] args) {
        SpringApplication.run(RelayAiApplication.class, args);
    }
}
