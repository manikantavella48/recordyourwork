package com.recordyourwork;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RecordYourWorkApplication {

    public static void main(String[] args) {
        SpringApplication.run(RecordYourWorkApplication.class, args);
    }
}
