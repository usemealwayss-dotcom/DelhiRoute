package com.example.delhiroute;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows a map of Delhi, takes a source and a destination typed by the user,
 * and displays the road distance and the approximate travel time.
 *
 * Map tiles : OpenStreetMap (osmdroid)       Search : Nominatim
 * Routing   : OSRM public server (falls back to a straight-line estimate offline)
 */
public class MainActivity extends Activity {
    private static final double DELHI_LAT = 28.6139, DELHI_LON = 77.2090;
    private static final double FALLBACK_SPEED_KMH = 25.0;   // typical city speed

    private MapView map;
    private EditText srcInput, dstInput;
    private TextView result;
    private Button go;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Delhi Route Finder");

        org.osmdroid.config.IConfigurationProvider cfg = Configuration.getInstance();
        cfg.setUserAgentValue("DelhiRouteFinder/1.0 (+https://github.com/usemealwayss-dotcom/DelhiRoute)");
        File base = new File(getCacheDir(), "osmdroid");
        cfg.setOsmdroidBasePath(base);
        cfg.setOsmdroidTileCache(new File(base, "tiles"));

        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        srcInput = new EditText(this);
        srcInput.setHint("Source (e.g. India Gate)");
        srcInput.setInputType(InputType.TYPE_CLASS_TEXT);
        srcInput.setSingleLine(true);
        dstInput = new EditText(this);
        dstInput.setHint("Destination (e.g. Red Fort)");
        dstInput.setInputType(InputType.TYPE_CLASS_TEXT);
        dstInput.setSingleLine(true);
        go = new Button(this);
        go.setText("Show distance & time");
        result = new TextView(this);
        result.setTextSize(16);
        result.setText("Enter a source and a destination in Delhi.");
        result.setPadding(0, pad / 2, 0, pad / 2);

        map = new MapView(this);

        map.setTileSource(
            new org.osmdroid.tileprovider.tilesource.XYTileSource(
                "OpenStreetMap",
                0, 19, 256, ".png",
                new String[]{"https://tile.openstreetmap.org/"},
                "© OpenStreetMap contributors"
            )
        );

        map.getOverlays().add(
            new org.osmdroid.views.overlay.CopyrightOverlay(this)
        );

        map.setMultiTouchControls(true);
        map.getController().setZoom(11.0);
        map.getController().setCenter(
            new GeoPoint(DELHI_LAT, DELHI_LON)
        );

        root.addView(srcInput);
        root.addView(dstInput);
        root.addView(go);
        root.addView(result);
        root.addView(map, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        go.setOnClickListener(v -> {
            String s = srcInput.getText().toString().trim();
            String d = dstInput.getText().toString().trim();
            if (s.isEmpty() || d.isEmpty()) { result.setText("Please enter both source and destination."); return; }
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
            go.setEnabled(false);
            result.setText("Searching...");
            new Thread(() -> findRoute(s, d)).start();
        });
    }

    // ---------------------------------------------------------------- work
    private void findRoute(String s, String d) {
        try {
            GeoPoint a = geocode(s), b = geocode(d);
            if (a == null || b == null) {
                finish((a == null ? "Source" : "Destination") + " not found in Delhi. Try a more specific name.", null, null, null);
                return;
            }
            List<GeoPoint> path = new ArrayList<>();
            double meters, seconds;
            String note = "";
            try {
                double[] r = route(a, b, path);
                meters = r[0]; seconds = r[1];
            } catch (Exception e) {            // routing server unreachable -> estimate
                path.clear(); path.add(a); path.add(b);
                meters = haversine(a, b) * 1.3;           // roads are longer than a straight line
                seconds = meters / 1000.0 / FALLBACK_SPEED_KMH * 3600.0;
                note = "\n(Estimate: road route unavailable)";
            }
            String text = String.format(java.util.Locale.US, "Distance: %.1f km\nApprox. time: %s%s",
                    meters / 1000.0, formatTime(seconds), note);
            finish(text, a, b, path);
        } catch (Exception e) {
            finish("Network error. Check your internet connection.", null, null, null);
        }
    }

    private void finish(String text, GeoPoint a, GeoPoint b, List<GeoPoint> path) {
        runOnUiThread(() -> {
            go.setEnabled(true);
            result.setText(text);
            if (a == null) return;
            map.getOverlays().clear();
            map.getOverlays().add(
                new org.osmdroid.views.overlay.CopyrightOverlay(this)
            );
            Polyline line = new Polyline();
            line.setPoints(path);
            line.getOutlinePaint().setColor(Color.BLUE);
            line.getOutlinePaint().setStrokeWidth(10f);
            map.getOverlays().add(line);
            map.getOverlays().add(marker(a, "Source"));
            map.getOverlays().add(marker(b, "Destination"));
            map.invalidate();
            map.post(() -> map.zoomToBoundingBox(BoundingBox.fromGeoPoints(path), true, 100));
        });
    }

    private Marker marker(GeoPoint p, String title) {
        Marker m = new Marker(map);
        m.setPosition(p);
        m.setTitle(title);
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        return m;
    }

    /** Looks a place name up with Nominatim, restricted to the Delhi area. */
    private GeoPoint geocode(String query) throws Exception {
        String url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&bounded=1"
                + "&viewbox=76.84,28.88,77.35,28.40&q=" + URLEncoder.encode(query + ", Delhi", "UTF-8");
        JSONArray arr = new JSONArray(http(url));
        if (arr.length() == 0) return null;
        JSONObject o = arr.getJSONObject(0);
        return new GeoPoint(Double.parseDouble(o.getString("lat")), Double.parseDouble(o.getString("lon")));
    }

    /** Asks OSRM for the driving route. Returns {meters, seconds}; fills 'path'. */
    private double[] route(GeoPoint a, GeoPoint b, List<GeoPoint> path) throws Exception {
        String url = "https://router.project-osrm.org/route/v1/driving/"
                + a.getLongitude() + "," + a.getLatitude() + ";" + b.getLongitude() + "," + b.getLatitude()
                + "?overview=full&geometries=geojson";
        JSONObject r = new JSONObject(http(url)).getJSONArray("routes").getJSONObject(0);
        JSONArray coords = r.getJSONObject("geometry").getJSONArray("coordinates");
        for (int i = 0; i < coords.length(); i++) {
            JSONArray c = coords.getJSONArray(i);
            path.add(new GeoPoint(c.getDouble(1), c.getDouble(0)));
        }
        return new double[]{r.getDouble("distance"), r.getDouble("duration")};
    }

    private String http(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setRequestProperty("User-Agent", getPackageName());
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally { c.disconnect(); }
    }

    private static double haversine(GeoPoint p, GeoPoint q) {
        double R = 6371000, dLat = Math.toRadians(q.getLatitude() - p.getLatitude());
        double dLon = Math.toRadians(q.getLongitude() - p.getLongitude());
        double x = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(p.getLatitude()))
                * Math.cos(Math.toRadians(q.getLatitude())) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return R * 2 * Math.atan2(Math.sqrt(x), Math.sqrt(1 - x));
    }

    private static String formatTime(double seconds) {
        long mins = Math.max(1, Math.round(seconds / 60.0));
        return mins >= 60 ? (mins / 60) + " h " + (mins % 60) + " min" : mins + " min";
    }

    @Override protected void onResume() { super.onResume(); map.onResume(); }
    @Override protected void onPause() { super.onPause(); map.onPause(); }
}
