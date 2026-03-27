package com.example.kakeibo.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.example.kakeibo")
public class KakeiboApplication {

    public static void main(String[] args) {
        SpringApplication.run(KakeiboApplication.class, args);
    }
}
