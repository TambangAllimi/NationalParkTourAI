package com.npjourney.pipeline.client;

/** KMA DFS Lambert conformal projection, 5 km grid (lat/lng in WGS84 degrees). */
public record KmaGrid(int nx, int ny) {
    public static KmaGrid from(double lat, double lng) {
        if (!Double.isFinite(lat) || !Double.isFinite(lng) || lat < 32 || lat > 40 || lng < 123 || lng > 133) {
            throw new IllegalArgumentException("Coordinates outside supported Korean forecast grid");
        }
        double rad = Math.PI / 180.0;
        double re = 6371.00877 / 5.0;
        double sn = Math.log(Math.cos(30 * rad) / Math.cos(60 * rad))
                / Math.log(Math.tan(Math.PI / 4 + 60 * rad / 2) / Math.tan(Math.PI / 4 + 30 * rad / 2));
        double sf = Math.pow(Math.tan(Math.PI / 4 + 30 * rad / 2), sn) * Math.cos(30 * rad) / sn;
        double ro = re * sf / Math.pow(Math.tan(Math.PI / 4 + 38 * rad / 2), sn);
        double ra = re * sf / Math.pow(Math.tan(Math.PI / 4 + lat * rad / 2), sn);
        double theta = (lng - 126) * rad * sn;
        return new KmaGrid((int) Math.floor(ra * Math.sin(theta) + 43 + 0.5),
                (int) Math.floor(ro - ra * Math.cos(theta) + 136 + 0.5));
    }
}
