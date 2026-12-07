package ru.hse.photochecker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PhotoCheckerApplication {

    public static void main(String[] args) {
        SpringApplication.run(PhotoCheckerApplication.class, args);
    }
}
