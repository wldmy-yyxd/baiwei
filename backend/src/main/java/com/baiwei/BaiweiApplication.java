package com.baiwei;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Redis starter is on the classpath but excluded by default (baiwei.redis.enabled=false):
// token blacklist is in-memory and Redis being unavailable must never block startup.
@SpringBootApplication(exclude = RedisAutoConfiguration.class)
@MapperScan("com.baiwei.mapper")
@EnableScheduling
public class BaiweiApplication {
    public static void main(String[] args) {
        SpringApplication.run(BaiweiApplication.class, args);
    }
}
