package de.anton.wannpasstes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class WannPasstEsApplication {

    public static void main(String[] args) {
        SpringApplication.run(WannPasstEsApplication.class, args);
    }

}
