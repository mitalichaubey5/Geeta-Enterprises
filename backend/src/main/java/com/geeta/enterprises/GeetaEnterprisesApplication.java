package com.geeta.enterprises;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class GeetaEnterprisesApplication {

    public static void main(String[] args) {
        SpringApplication.run(GeetaEnterprisesApplication.class, args);
    }
}
