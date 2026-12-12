package com.car2hass;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.car2hass.vehicle.ValueStore;
import com.car2hass.vehicle.VehicleTabState;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Owns the vehicle tab: WebView, details, demo switches and staleness. */
public final class VehicleTabController {

    private static final String TAG = "VehicleTab";
    private static final String ASSET_DIR = "vehicle/";
    private static final Set<String> PARTS = new HashSet<>(Arrays.asList(
            "door-fl", "door-fr", "door-rl", "door-rr",
            "window-fl", "window-fr", "window-rl", "window-rr",
            "headlights", "sidelights", "brake", "turn-left", "turn-right",
            "engine"));

    private final Activity activity;
    private final VehicleTabState mapper = new VehicleTabState();
    private final Map<String, Boolean> demo = new LinkedHashMap<>();

    private WebView webView;
    private LinearLayout root;
    private FrameLayout stage;
    private ScrollView panel;
    private TextView title;
    private TextView details;
    private TextView stale;
    private TextView demoBanner;
    private LinearLayout demoPanel;
    private Switch demoSwitch;

    private boolean loaded;
    private boolean demoMode;
    private boolean updatingDemo;
    private String lastJson = "";
    private String selectedPart;
    private VehicleTabState.Snapshot snapshot;
    private ValueStore lastStore;

    public VehicleTabController(Activity activity) {
        this.activity = activity;
    }

    public void setup(View view) {
        root = view.findViewById(R.id.vehicleRoot);
        stage = view.findViewById(R.id.vehicleStage);
        panel = view.findViewById(R.id.vehiclePanel);
        title = view.findViewById(R.id.vehicleTitle);
        details = view.findViewById(R.id.vehicleDetails);
        stale = view.findViewById(R.id.vehicleStale);
        demoBanner = view.findViewById(R.id.vehicleDemoBanner);
        demoPanel = view.findViewById(R.id.vehicleDemoPanel);
        demoSwitch = view.findViewById(R.id.vehicleDemoSwitch);
        webView = view.findViewById(R.id.vehicleWebView);

        String make = AppConfig.getVehicleMake(activity);
        if (make != null && !make.trim().isEmpty()) {
            title.setText(make.trim());
        }
        details.setText(R.string.vehicle_details_hint);
        configureWebView();
        demoSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!updatingDemo) setDemoMode(checked);
        });
        buildDemoPanel();
        applyOrientation();
    }

    private void configureWebView() {
        if (webView == null) return;
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setAllowContentAccess(false);
        settings.setDomStorageEnabled(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setSupportZoom(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        webView.setBackgroundColor(Color.TRANSPARENT);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.addJavascriptInterface(new WebBridge(), "CarBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                webView.evaluateJavascript("if (window.layout) layout();", null);
                sendLastJson();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true;
            }
        });
    }

    private void ensureLoaded() {
        if (loaded || webView == null) return;
        try {
            String svg = readAsset(ASSET_DIR + "byd-song-pro-native.svg");
            String html = readAsset(ASSET_DIR + "index.html")
                    .replace("<!--SVG-->", svg);
            webView.loadDataWithBaseURL(
                    "file:///android_asset/vehicle/", html, "text/html", "UTF-8", null);
            loaded = true;
        } catch (IOException e) {
            Log.e(TAG, "vehicle assets: " + e.getMessage());
            details.setText(R.string.vehicle_no_data);
        }
    }

    private String readAsset(String path) throws IOException {
        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(activity.getAssets().open(path), "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) out.append(line).append('\n');
        }
        return out.toString();
    }

    public void render(ValueStore store) {
        lastStore = store;
        if (store == null || webView == null) return;
        long now = System.currentTimeMillis();
        snapshot = demoMode
                ? VehicleTabState.demoSnapshot(demo, now)
                : mapper.build(store, now);
        applySnapshot(snapshot);
    }

    private void applySnapshot(VehicleTabState.Snapshot next) {
        if (next == null) return;
        snapshot = next;
        if (!next.json.equals(lastJson)) {
            lastJson = next.json;
            sendLastJson();
        }
        stale.setVisibility(!demoMode && next.stale ? View.VISIBLE : View.GONE);
        if (selectedPart != null) showDetails(selectedPart);
    }

    private void sendLastJson() {
        if (webView == null || lastJson.isEmpty()) return;
        webView.evaluateJavascript("window.setCarState(" + lastJson + ");", null);
    }

    public void onPartTap(String part) {
        if (!isKnownPart(part)) return;
        selectedPart = part;
        showDetails(part);
    }

    private void showDetails(String part) {
        if (snapshot == null) {
            details.setText(R.string.vehicle_details_hint);
            return;
        }
        VehicleTabState.PartState state = snapshot.parts.get(part);
        if (state == null) {
            details.setText(R.string.vehicle_no_data);
            return;
        }
        StringBuilder text = new StringBuilder();
        text.append(partName(part)).append('\n');
        text.append(stateText(part, state)).append('\n');
        if ("demo".equals(state.source)) {
            text.append(activity.getString(R.string.vehicle_source_demo));
        } else {
            text.append(activity.getString(R.string.vehicle_updated,
                    state.updatedAt > 0 ? time(state.updatedAt) : "—"));
            if (state.source != null && !state.source.isEmpty()) {
                text.append('\n').append(activity.getString(R.string.vehicle_source,
                        state.source));
            }
        }
        if (state.stale) {
            text.append('\n').append(activity.getString(R.string.vehicle_stale));
        }
        if ("brake".equals(part)) {
            text.append('\n').append(activity.getString(R.string.vehicle_brake_note));
            if (state.percent != null) {
                text.append(" (").append(Math.round(state.percent)).append("%)");
            }
        }
        details.setText(text.toString());
    }

    private String partName(String part) {
        switch (part) {
            case "door-fl": return activity.getString(R.string.sensor_driver_door);
            case "door-fr": return activity.getString(R.string.sensor_passenger_door);
            case "door-rl": return activity.getString(R.string.sensor_rear_left_door);
            case "door-rr": return activity.getString(R.string.sensor_rear_right_door);
            case "window-fl": return activity.getString(R.string.sensor_window_fl);
            case "window-fr": return activity.getString(R.string.sensor_window_fr);
            case "window-rl": return activity.getString(R.string.sensor_window_rl);
            case "window-rr": return activity.getString(R.string.sensor_window_rr);
            case "headlights": return activity.getString(R.string.vehicle_headlights);
            case "sidelights": return activity.getString(R.string.sensor_sidelights);
            case "brake": return activity.getString(R.string.sensor_brake_pedal);
            case "turn-left": return activity.getString(R.string.sensor_left_turn);
            case "turn-right": return activity.getString(R.string.sensor_right_turn);
            case "engine": return activity.getString(R.string.vehicle_engine);
            default: return part;
        }
    }

    private String stateText(String part, VehicleTabState.PartState state) {
        if ("unknown".equals(state.state)) {
            return activity.getString(R.string.vehicle_no_data);
        }
        if ("open".equals(state.state)) {
            String open = activity.getString(R.string.vehicle_state_open);
            if (state.percent != null && part.startsWith("window-")) {
                return open + " " + Math.round(state.percent) + "%";
            }
            return open;
        }
        if ("closed".equals(state.state)) {
            return activity.getString(R.string.vehicle_state_closed);
        }
        if ("on".equals(state.state)) {
            return activity.getString(R.string.vehicle_state_on);
        }
        if ("off".equals(state.state)) {
            return activity.getString(R.string.vehicle_state_off);
        }
        return activity.getString(R.string.vehicle_no_data);
    }

    private static String time(long at) {
        return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(at));
    }

    public void setDemoMode(boolean on) {
        if (demoMode == on) return;
        demoMode = on;
        demoBanner.setVisibility(on ? View.VISIBLE : View.GONE);
        demoPanel.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            initDemoFromSnapshot();
            applyDemo();
        } else {
            render(lastStore);
        }
    }

    private void initDemoFromSnapshot() {
        demo.clear();
        if (snapshot != null) {
            for (Map.Entry<String, VehicleTabState.PartState> e : snapshot.parts.entrySet()) {
                demo.put(e.getKey(), "open".equals(e.getValue().state)
                        || "on".equals(e.getValue().state));
            }
        }
        demo.put("hazard", false);
        syncDemoSwitches();
    }

    private void applyDemo() {
        if (!demoMode) return;
        snapshot = VehicleTabState.demoSnapshot(demo, System.currentTimeMillis());
        applySnapshot(snapshot);
    }

    private void buildDemoPanel() {
        addDemoSwitch("door-fl", R.string.sensor_driver_door);
        addDemoSwitch("door-fr", R.string.sensor_passenger_door);
        addDemoSwitch("door-rl", R.string.sensor_rear_left_door);
        addDemoSwitch("door-rr", R.string.sensor_rear_right_door);
        addDemoSwitch("window-fl", R.string.sensor_window_fl);
        addDemoSwitch("window-fr", R.string.sensor_window_fr);
        addDemoSwitch("window-rl", R.string.sensor_window_rl);
        addDemoSwitch("window-rr", R.string.sensor_window_rr);
        addDemoSwitch("headlights", R.string.vehicle_headlights);
        addDemoSwitch("sidelights", R.string.sensor_sidelights);
        addDemoSwitch("brake", R.string.sensor_brake_pedal);
        addDemoSwitch("engine", R.string.vehicle_engine);
        addDemoSwitch("turn-left", R.string.sensor_left_turn);
        addDemoSwitch("turn-right", R.string.sensor_right_turn);
        addDemoSwitch("hazard", R.string.sensor_hazard);
    }

    private void addDemoSwitch(String part, int label) {
        Switch control = new Switch(activity);
        control.setText(label);
        control.setTextSize(12f);
        control.setTag(part);
        control.setOnCheckedChangeListener((button, checked) -> {
            if (updatingDemo) return;
            updatingDemo = true;
            demo.put(part, checked);
            if ("hazard".equals(part)) {
                demo.put("turn-left", checked);
                demo.put("turn-right", checked);
                setDemoChecked("turn-left", checked);
                setDemoChecked("turn-right", checked);
            } else if (("turn-left".equals(part) || "turn-right".equals(part)) && checked) {
                demo.put("hazard", false);
                setDemoChecked("hazard", false);
            }
            updatingDemo = false;
            applyDemo();
        });
        demoPanel.addView(control, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void setDemoChecked(String part, boolean checked) {
        for (int i = 0; i < demoPanel.getChildCount(); i++) {
            View child = demoPanel.getChildAt(i);
            if (part.equals(child.getTag()) && child instanceof Switch) {
                ((Switch) child).setChecked(checked);
            }
        }
    }

    private void syncDemoSwitches() {
        updatingDemo = true;
        for (int i = 0; i < demoPanel.getChildCount(); i++) {
            View child = demoPanel.getChildAt(i);
            if (child instanceof Switch && child.getTag() != null) {
                ((Switch) child).setChecked(Boolean.TRUE.equals(
                        demo.get(String.valueOf(child.getTag()))));
            }
        }
        updatingDemo = false;
    }

    public void applyOrientation() {
        if (root == null || stage == null || panel == null) return;
        boolean portrait = activity.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_PORTRAIT;
        root.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams stageParams;
        LinearLayout.LayoutParams panelParams;
        if (portrait) {
            stageParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.6f);
            panelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.4f);
        } else {
            stageParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            panelParams = new LinearLayout.LayoutParams(
                    dp(320), ViewGroup.LayoutParams.MATCH_PARENT, 0f);
        }
        stage.setLayoutParams(stageParams);
        panel.setLayoutParams(panelParams);
        root.requestLayout();
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    public void onTabSelected() {
        ensureLoaded();
        applyOrientation();
        if (webView != null) webView.onResume();
    }

    public void onTabHidden() {
        if (webView != null) webView.onPause();
    }

    public void onPause() {
        if (webView != null) webView.onPause();
    }

    public void onResume() {
        if (webView != null) webView.onResume();
    }

    public void destroy() {
        if (webView != null) {
            webView.removeJavascriptInterface("CarBridge");
            webView.loadUrl("about:blank");
            if (webView.getParent() instanceof ViewGroup) {
                ((ViewGroup) webView.getParent()).removeView(webView);
            }
            webView.destroy();
            webView = null;
        }
    }

    private static boolean isKnownPart(String part) {
        return part != null && PARTS.contains(part);
    }

    private final class WebBridge {
        @JavascriptInterface
        public void onPartTap(String part) {
            activity.runOnUiThread(() -> VehicleTabController.this.onPartTap(part));
        }
    }
}
