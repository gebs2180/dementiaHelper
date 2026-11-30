package com.dementiahelper.ingest;

import com.dementiahelper.directory.ResourceInput;

/** Great-circle distance, for picking the nearest site and spotting a listing that moved. */
final class Geo {

    private static final double EARTH_RADIUS_MILES = 3958.8;

    private Geo() {
    }

    static double miles(ResourceInput.Point a, ResourceInput.Point b) {
        double lat1 = Math.toRadians(a.latitude());
        double lat2 = Math.toRadians(b.latitude());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(b.longitude() - a.longitude());
        double h = Math.pow(Math.sin(dLat / 2), 2) + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * EARTH_RADIUS_MILES * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
