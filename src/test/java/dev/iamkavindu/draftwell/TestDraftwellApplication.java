package dev.iamkavindu.draftwell;

import org.springframework.boot.SpringApplication;

public class TestDraftwellApplication {

    public static void main(String[] args) {
        SpringApplication.from(DraftwellApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
