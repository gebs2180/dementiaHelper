package com.dementiahelper;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** Module boundaries (identity, notify, and directory, ingest, review and tracking as they fill): no cycles, no reaching into internals. */
class ModularityTest {

    @Test
    void modulesRespectTheirBoundaries() {
        ApplicationModules.of(DementiahelperApplication.class).verify();
    }
}
