package de.anton.wannpasstes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Entry point. Scheduling is used to delete expired joint plannings. */
@SpringBootApplication
@EnableScheduling
public class WannPasstEsApplication {

    public static void main(String[] args) {
        SpringApplication.run(WannPasstEsApplication.class, args);
    }

}
