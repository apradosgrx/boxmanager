package com.boxmanager.config;

import com.boxmanager.service.DataExportService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Writes the JSON copy of the data once the application is up (after the {@link DataLoader} has run). */
@Component
@Order(DataExportRunner.ORDER)
public class DataExportRunner implements ApplicationRunner {

    /** Runs after the data loader, which has a lower number. */
    static final int ORDER = 100;

    private final DataExportService export;

    public DataExportRunner(DataExportService export) {
        this.export = export;
    }

    @Override
    public void run(ApplicationArguments args) {
        export.exportIfEnabled();
    }
}
