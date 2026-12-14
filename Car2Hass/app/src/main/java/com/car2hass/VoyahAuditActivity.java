package com.car2hass;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.car2hass.vehicle.VoyahAuditModel;
import com.car2hass.vehicle.VoyahAuditRunner;
import com.car2hass.vehicle.VoyahAuditStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

/**
 * Guided, read-only Voyah Free sensor audit. Records a short focused probe,
 * lets the tester add observations/comment, previews locally and only then
 * uploads the report explicitly.
 */
public class VoyahAuditActivity extends BaseLocalizedActivity {

    private EditText etTweaks;
    private EditText etComment;
    private TextView tvStatus;
    private TextView tvDraft;
    private Button btnStart;
    private Button btnStop;
    private Button btnPedalUp;
    private Button btnPedalDown;
    private Button btnAverage;
    private Button btnObserve;
    private Button btnPreview;
    private Button btnSend;
    private Button btnRetry;

    private JSONObject draft;
    private volatile VoyahAuditRunner.Cancel cancel;
    private boolean running;
    private boolean previewed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        new CrashLogger(this).register();
        setContentView(buildLayout());
        draft = VoyahAuditStore.loadDraft(this);
        if (draft == null) draft = new JSONObject();
        etTweaks.setText(draft.optString("voyah_tweaks_version", ""));
        etComment.setText(draft.optString("comment", ""));
        renderState();
    }

    @Override
    protected void onDestroy() {
        if (cancel != null) cancel.requested = true;
        super.onDestroy();
    }

    private View buildLayout() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText(R.string.voyah_audit_title);
        title.setTextSize(18);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView intro = new TextView(this);
        intro.setText(R.string.voyah_audit_intro);
        intro.setTextSize(13);
        intro.setPadding(0, dp(6), 0, dp(10));
        root.addView(intro);

        etTweaks = new EditText(this);
        etTweaks.setHint(R.string.voyah_audit_tweaks_hint);
        etTweaks.setSingleLine(true);
        root.addView(etTweaks);

        LinearLayout recordRow = new LinearLayout(this);
        recordRow.setOrientation(LinearLayout.HORIZONTAL);
        recordRow.setPadding(0, dp(8), 0, dp(8));
        btnStart = new Button(this);
        btnStart.setText(R.string.voyah_audit_start);
        btnStart.setOnClickListener(v -> startRecording());
        btnStop = new Button(this);
        btnStop.setText(R.string.voyah_audit_stop);
        btnStop.setOnClickListener(v -> stopRecording());
        recordRow.addView(btnStart, new LinearLayout.LayoutParams(0, dp(48), 1));
        recordRow.addView(btnStop, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(recordRow);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(13);
        tvStatus.setPadding(0, 0, 0, dp(8));
        root.addView(tvStatus);

        LinearLayout pedalRow = new LinearLayout(this);
        pedalRow.setOrientation(LinearLayout.HORIZONTAL);
        btnPedalUp = new Button(this);
        btnPedalUp.setText(R.string.voyah_audit_pedal_released);
        btnPedalUp.setOnClickListener(v -> addObservation("brake_pedal", "released", "", "P", ""));
        btnPedalDown = new Button(this);
        btnPedalDown.setText(R.string.voyah_audit_pedal_pressed);
        btnPedalDown.setOnClickListener(v -> addObservation("brake_pedal", "pressed", "", "P", ""));
        pedalRow.addView(btnPedalUp, new LinearLayout.LayoutParams(0, dp(48), 1));
        pedalRow.addView(btnPedalDown, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(pedalRow);

        LinearLayout obsRow = new LinearLayout(this);
        obsRow.setOrientation(LinearLayout.HORIZONTAL);
        btnObserve = new Button(this);
        btnObserve.setText(R.string.voyah_audit_add_observation);
        btnObserve.setOnClickListener(v -> showObservationDialog());
        btnAverage = new Button(this);
        btnAverage.setText(R.string.voyah_audit_take_average);
        btnAverage.setOnClickListener(v -> takeAverageFuel());
        obsRow.addView(btnObserve, new LinearLayout.LayoutParams(0, dp(48), 1));
        obsRow.addView(btnAverage, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(obsRow);

        TextView commentLabel = new TextView(this);
        commentLabel.setText(R.string.voyah_audit_comment);
        commentLabel.setTextSize(13);
        commentLabel.setPadding(0, dp(10), 0, dp(4));
        root.addView(commentLabel);

        etComment = new EditText(this);
        etComment.setHint(R.string.voyah_audit_comment_hint);
        etComment.setMinLines(3);
        etComment.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        etComment.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { markChanged(); }
        });
        root.addView(etComment);

        btnPreview = new Button(this);
        btnPreview.setText(R.string.voyah_audit_preview);
        btnPreview.setOnClickListener(v -> previewReport());
        root.addView(btnPreview);

        btnSend = new Button(this);
        btnSend.setText(R.string.voyah_audit_send);
        btnSend.setOnClickListener(v -> sendReport());
        root.addView(btnSend);

        btnRetry = new Button(this);
        btnRetry.setText(R.string.voyah_audit_retry);
        btnRetry.setOnClickListener(v -> sendReport());
        root.addView(btnRetry);

        tvDraft = new TextView(this);
        tvDraft.setTextSize(11);
        tvDraft.setPadding(0, dp(8), 0, 0);
        root.addView(tvDraft);
        return scroll;
    }

    private void startRecording() {
        if (running) return;
        JSONArray existingManual = draft.optJSONArray("manual_observations");
        if (draft.optJSONObject("report") != null
                && (etComment.getText().length() > 0
                || (existingManual != null && existingManual.length() > 0))) {
            new AlertDialog.Builder(this)
                    .setMessage(R.string.voyah_audit_new_session_confirm)
                    .setPositiveButton(android.R.string.ok, (d, w) -> beginNewSession())
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        beginNewSession();
    }

    private void beginNewSession() {
        String id = UUID.randomUUID().toString();
        String started = VoyahAuditRunner.utcNow();
        draft = new JSONObject();
        try {
            draft.put("report_id", id);
            draft.put("started_at_utc", started);
            draft.put("voyah_tweaks_version", etTweaks.getText().toString().trim());
            draft.put("comment", etComment.getText().toString());
            draft.put("manual_observations", new JSONArray());
            VoyahAuditStore.saveDraft(this, draft);
        } catch (Exception ignored) {}
        previewed = false;
        runProbe(id, started);
    }

    private void runProbe(String id, String started) {
        running = true;
        cancel = new VoyahAuditRunner.Cancel();
        VoyahAuditRunner.Cancel token = cancel;
        renderState();
        tvStatus.setText(R.string.voyah_audit_recording);
        String tweaks = etTweaks.getText().toString().trim();
        new Thread(() -> {
            VoyahAuditRunner.Result result = VoyahAuditRunner.run(
                    this, id, started, tweaks, token,
                    (done, total, key) -> runOnUiThread(() ->
                            tvStatus.setText(getString(R.string.voyah_audit_progress,
                                    done, total, key))));
            runOnUiThread(() -> {
                running = false;
                if (result.report != null) {
                    try {
                        draft.put("report", result.report);
                        draft.put("completed", result.completed);
                        draft.put("ended_at_utc", VoyahAuditRunner.utcNow());
                        VoyahAuditStore.saveDraft(this, draft);
                    } catch (Exception ignored) {}
                }
                previewed = false;
                renderState();
                tvStatus.setText(result.completed
                        ? R.string.voyah_audit_recording_done
                        : R.string.voyah_audit_recording_stopped);
            });
        }, "voyah-audit").start();
    }

    private void stopRecording() {
        if (cancel != null) cancel.requested = true;
        btnStop.setEnabled(false);
        tvStatus.setText(R.string.voyah_audit_stopping);
    }

    private void showObservationDialog() {
        if (draft.optJSONObject("report") == null) {
            Toast.makeText(this, R.string.voyah_audit_start_first, Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        EditText sensor = new EditText(this); sensor.setHint(R.string.voyah_audit_sensor);
        EditText value = new EditText(this); value.setHint(R.string.voyah_audit_value);
        EditText unit = new EditText(this); unit.setHint(R.string.voyah_audit_unit);
        EditText mode = new EditText(this); mode.setHint(R.string.voyah_audit_mode);
        EditText note = new EditText(this); note.setHint(R.string.voyah_audit_note);
        box.addView(sensor); box.addView(value); box.addView(unit);
        box.addView(mode); box.addView(note);
        new AlertDialog.Builder(this)
                .setTitle(R.string.voyah_audit_observation_title)
                .setView(box)
                .setPositiveButton(R.string.voyah_audit_save, (d, w) ->
                        addObservation(sensor.getText().toString().trim(),
                                value.getText().toString().trim(),
                                unit.getText().toString().trim(),
                                mode.getText().toString().trim(),
                                note.getText().toString().trim()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void addObservation(String sensor, String value, String unit,
            String mode, String note) {
        if (sensor.isEmpty() || value.isEmpty()) {
            Toast.makeText(this, R.string.voyah_audit_observation_required, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            JSONArray manual = draft.optJSONArray("manual_observations");
            if (manual == null) manual = new JSONArray();
            long now = System.currentTimeMillis();
            long previous = 0L;
            if (manual.length() > 0) {
                previous = manual.optJSONObject(manual.length() - 1).optLong("at_ms", 0L);
            }
            JSONObject o = new JSONObject();
            o.put("id", UUID.randomUUID().toString());
            o.put("sensor", sensor);
            o.put("value", value);
            o.put("unit", unit.isEmpty() ? JSONObject.NULL : unit);
            o.put("mode", mode);
            o.put("note", note);
            o.put("at_ms", now);
            o.put("at_utc", isoUtc(now));
            o.put("delta_s", previous == 0L ? 0 : Math.max(0, (now - previous) / 1000));
            manual.put(o);
            draft.put("manual_observations", manual);
            VoyahAuditStore.saveDraft(this, draft);
            markChanged();
            tvStatus.setText(getString(R.string.voyah_audit_observations, manual.length()));
        } catch (Exception e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void takeAverageFuel() {
        JSONObject report = draft.optJSONObject("report");
        if (report == null) {
            Toast.makeText(this, R.string.voyah_audit_start_first, Toast.LENGTH_LONG).show();
            return;
        }
        JSONObject live = report.optJSONObject("voyah_audit");
        live = live == null ? null : live.optJSONObject("priority");
        live = live == null ? null : live.optJSONObject("fuel_consumption_avg");
        live = live == null ? null : live.optJSONObject("live");
        String value = live == null ? "" : live.optString("value", "");
        if (value.isEmpty() || "---".equals(value) || "sentinel".equalsIgnoreCase(value)
                || "unsupported".equalsIgnoreCase(value)) {
            Toast.makeText(this, R.string.voyah_audit_average_unavailable,
                    Toast.LENGTH_LONG).show();
            return;
        }
        addObservation("fuel_consumption_avg", value, "L/100km", "", "Car2Hass live");
    }

    private void previewReport() {
        JSONObject report = applyEdits();
        if (report == null) {
            Toast.makeText(this, R.string.voyah_audit_no_report, Toast.LENGTH_LONG).show();
            return;
        }
        if (!VoyahAuditStore.writeReport(this, report)) {
            Toast.makeText(this, R.string.voyah_audit_local_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        previewed = true;
        renderState();
        String summary = summarize(report);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.voyah_audit_report_title)
                .setMessage(summary)
                .setPositiveButton(R.string.voyah_audit_send, (d, w) -> sendReport())
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.show();
        tvStatus.setText(R.string.voyah_audit_preview_done);
    }

    private JSONObject applyEdits() {
        JSONObject report = draft.optJSONObject("report");
        if (report == null) return null;
        try {
            JSONObject audit = report.optJSONObject("voyah_audit");
            if (audit == null) audit = new JSONObject();
            JSONArray manual = draft.optJSONArray("manual_observations");
            audit.put("manual_observations", manual == null ? new JSONArray() : manual);
            audit.put("comment", etComment.getText().toString());
            audit.put("voyah_tweaks_version", etTweaks.getText().toString().trim());
            report.put("voyah_audit", audit);
            draft.put("comment", etComment.getText().toString());
            draft.put("voyah_tweaks_version", etTweaks.getText().toString().trim());
            VoyahAuditStore.saveDraft(this, draft);
        } catch (Exception ignored) {}
        return report;
    }

    private void sendReport() {
        if (!previewed) {
            Toast.makeText(this, R.string.voyah_audit_preview_first, Toast.LENGTH_LONG).show();
            return;
        }
        JSONObject report = applyEdits();
        if (report == null || !VoyahAuditStore.writeReport(this, report)) {
            Toast.makeText(this, R.string.voyah_audit_no_report, Toast.LENGTH_LONG).show();
            return;
        }
        btnSend.setEnabled(false);
        btnRetry.setEnabled(false);
        tvStatus.setText(R.string.voyah_audit_sending);
        String path = VoyahAuditStore.reportFile(this).getAbsolutePath();
        new Thread(() -> {
            ProbeUploader.Result r = ProbeUploader.uploadResult(this, path);
            runOnUiThread(() -> {
                renderState();
                if (r.ok) {
                    String id = r.reportId.isEmpty()
                            ? draft.optString("report_id") : r.reportId;
                    String time = r.receivedAt.isEmpty() ? isoUtc(System.currentTimeMillis())
                            : r.receivedAt;
                    tvStatus.setText(getString(R.string.voyah_audit_sent, id, time)
                            + (r.duplicate ? "\n" + getString(R.string.voyah_audit_duplicate) : ""));
                } else {
                    tvStatus.setText(getString(R.string.voyah_audit_send_failed,
                            r.code == 0 ? "network" : String.valueOf(r.code)));
                    Toast.makeText(this, R.string.voyah_audit_local_kept,
                            Toast.LENGTH_LONG).show();
                }
            });
        }, "voyah-audit-upload").start();
    }

    private void markChanged() {
        if (running) return;
        previewed = false;
        renderState();
        try {
            draft.put("comment", etComment.getText().toString());
            draft.put("voyah_tweaks_version", etTweaks.getText().toString().trim());
            VoyahAuditStore.saveDraft(this, draft);
        } catch (Exception ignored) {}
    }

    private void renderState() {
        boolean hasReport = draft.optJSONObject("report") != null;
        btnStart.setEnabled(!running);
        btnStop.setEnabled(running);
        btnPedalUp.setEnabled(!running && hasReport);
        btnPedalDown.setEnabled(!running && hasReport);
        btnAverage.setEnabled(!running && hasReport);
        btnObserve.setEnabled(!running && hasReport);
        btnPreview.setEnabled(!running && hasReport);
        btnSend.setEnabled(!running && hasReport && previewed);
        btnRetry.setEnabled(!running && hasReport);
        if (tvDraft != null) {
            tvDraft.setText(R.string.voyah_audit_local_hint);
        }
    }

    private String summarize(JSONObject report) {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append(getString(R.string.voyah_audit_app,
                    report.optString("app_version", ""))).append('\n');
            JSONObject audit = report.optJSONObject("voyah_audit");
            if (audit != null) {
                sb.append(getString(R.string.voyah_audit_window,
                        audit.optString("started_at_utc", ""),
                        audit.optString("ended_at_utc", ""))).append('\n');
                JSONObject priority = audit.optJSONObject("priority");
                if (priority != null) {
                    for (String key : VoyahAuditModel.PRIORITY) {
                        JSONObject k = priority.optJSONObject(key);
                        if (k == null) continue;
                        JSONObject attempts = k.optJSONObject("attempts");
                        StringBuilder states = new StringBuilder();
                        if (attempts != null) {
                            java.util.Iterator<String> it = attempts.keys();
                            while (it.hasNext()) {
                                String ch = it.next();
                                JSONObject a = attempts.optJSONObject(ch);
                                if (states.length() > 0) states.append(", ");
                                states.append(ch).append('=')
                                        .append(a == null ? "?" : a.optString("status"));
                            }
                        }
                        sb.append(key).append(": ")
                                .append(states.length() == 0 ? "not_checked" : states)
                                .append('\n');
                    }
                }
                JSONArray manual = audit.optJSONArray("manual_observations");
                sb.append(getString(R.string.voyah_audit_manual_count,
                        manual == null ? 0 : manual.length())).append('\n');
                String comment = audit.optString("comment", "");
                if (!comment.isEmpty()) {
                    sb.append(getString(R.string.voyah_audit_comment)).append(": ")
                            .append(comment).append('\n');
                }
            }
        } catch (Exception e) {
            sb.append(e.getMessage());
        }
        return sb.toString();
    }

    private static String isoUtc(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
