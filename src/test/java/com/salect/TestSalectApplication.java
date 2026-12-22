package com.salect;

import org.springframework.boot.SpringApplication;

public class TestSalectApplication {

    public static void main(String[] args) {
        SpringApplication.from(SalectApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
