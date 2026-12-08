package ru.hockey.stats;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class HockeyStatsApplication {

    public static void main(String[] args) {
        SpringApplication.run(HockeyStatsApplication.class, args);
    }
}
