package com.dementiahelper.ingest;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** The pilot counties, compared without regard to case ("FRANKLIN", "Franklin", "Franklin County"). */
final class Pilot {

    private Pilot() {
    }

    static Set<String> counties(IngestProperties properties) {
        return properties.counties().stream().map(Pilot::key).collect(Collectors.toUnmodifiableSet());
    }

    static boolean inPilot(Set<String> counties, String county) {
        return county != null && counties.contains(key(county));
    }

    /** The county's name as listings show it: "FRANKLIN" or "Franklin County" become "Franklin". */
    static String display(String county) {
        if (county == null || county.isBlank()) {
            return null;
        }
        return Fields.titleCase(county.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+COUNTY$", ""));
    }

    private static String key(String county) {
        return county.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+county$", "");
    }
}
