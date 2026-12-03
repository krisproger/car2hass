package com.car2hass.vehicle;

import org.json.JSONObject;

import java.io.File;

public class ResearchCheckpointTest {
    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "c2h-checkpoint-test");
        dir.mkdirs();
        ResearchCheckpoint.clear(dir);
        JSONObject r = new JSONObject();
        r.put("app_version", "test");
        if (!ResearchCheckpoint.write(dir, r, "running", 10, 265)) throw new AssertionError("write");
        JSONObject got = ResearchCheckpoint.read(dir);
        if (got == null || !"running".equals(got.getString("status"))) throw new AssertionError("status");
        if (got.getInt("done") != 10 || got.getInt("total") != 265) throw new AssertionError("progress");
        if (!ResearchCheckpoint.isUnfinished(got)) throw new AssertionError("unfinished");
        if (!ResearchCheckpoint.markStatus(dir, "incomplete")) throw new AssertionError("mark");
        if (!"incomplete".equals(ResearchCheckpoint.read(dir).getString("status"))) throw new AssertionError("marked");
        ResearchCheckpoint.clear(dir);
        if (ResearchCheckpoint.read(dir) != null) throw new AssertionError("clear");
        System.out.println("All ResearchCheckpoint tests passed.");
    }
}
