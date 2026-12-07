package ru.hse.photochecker.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** MyBatis: репозитории чтения и изменения — отдельные пакеты. */
@Configuration
@EnableTransactionManagement
@MapperScan({"ru.hse.photochecker.repository.read", "ru.hse.photochecker.repository.write"})
public class DataConfig {
}
