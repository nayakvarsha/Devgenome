package com.devgenome;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class DevGenomeApplication {
    public static void main(String[] args) {
        SpringApplication.run(DevGenomeApplication.class, args);
    }
}
