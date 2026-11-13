package kakeibo.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Spring Boot entry point for the Kakeibo backend application. */
@SpringBootApplication(scanBasePackages = "kakeibo")
public class KakeiboApplication {

    public static void main(String[] args) {
        SpringApplication.run(KakeiboApplication.class, args);
    }
}
