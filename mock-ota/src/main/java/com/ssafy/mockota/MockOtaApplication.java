package com.ssafy.mockota;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MockOtaApplication {

    public static void main(String[] args) {
        SpringApplication.run(MockOtaApplication.class, args);
    }

}
