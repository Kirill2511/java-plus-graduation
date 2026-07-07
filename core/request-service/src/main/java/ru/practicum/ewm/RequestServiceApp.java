package ru.practicum.ewm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(scanBasePackages = {"ru.practicum.ewm", "ru.practicum.client"})
@EnableFeignClients(basePackages = "ru.practicum.ewm.internal.client")
public class RequestServiceApp {

    public static void main(String[] args) {
        SpringApplication.run(RequestServiceApp.class, args);
    }
}
