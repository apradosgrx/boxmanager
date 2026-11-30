package com.boxmanager.config;

import com.boxmanager.service.ScheduleGeneratorService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Fills the schedule for the next weeks once the application is up (after the {@link DataLoader}). */
@Component
@Order(50)
public class ScheduleGeneratorRunner implements ApplicationRunner {

    private final ScheduleGeneratorService generator;

    public ScheduleGeneratorRunner(ScheduleGeneratorService generator) {
        this.generator = generator;
    }

    @Override
    public void run(ApplicationArguments args) {
        generator.topUpIfEnabled();
    }
}
