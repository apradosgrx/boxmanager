package com.boxmanager.config;

import com.boxmanager.service.RenewalService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Renews the memberships that ran out while the application was off (after the data loader and the timetable). */
@Component
@Order(60)
public class RenewalRunner implements ApplicationRunner {

    private final RenewalService renewals;

    public RenewalRunner(RenewalService renewals) {
        this.renewals = renewals;
    }

    @Override
    public void run(ApplicationArguments args) {
        renewals.renewIfEnabled();
    }
}
