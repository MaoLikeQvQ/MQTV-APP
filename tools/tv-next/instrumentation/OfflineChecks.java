package com.fongmi.android.tv.probe;

import com.fongmi.android.tv.webui.service.NativeAppService;

import org.json.JSONObject;

/** Negative cases run against only the task created by SubscriptionProbe on its isolated device. */
final class OfflineChecks {

    private OfflineChecks() {}

    static void boundary(NativeAppService service, JSONObject command, JSONObject task) throws Exception {
        JSONObject duplicate = service.execute("offline.enqueue", copy(command));
        String id = task.getString("taskId");
        if (!id.equals(duplicate.getString("taskId"))) throw new AssertionError("duplicate offline task");
        if (task.has("androidId") || task.has("url") || task.has("path") || task.has("uriDigest"))
            throw new AssertionError("private task data exposed");
        int cid = task.getInt("cid");
        JSONObject selected = new JSONObject().put("cid", cid).put("taskId", id);
        reject(service, "offline.enqueue", copy(command).put("url", "https://invalid.example/file.mp4"));
        reject(service, "offline.enqueue", copy(command).put("episodeId", "https://invalid.example/file.mp4"));
        reject(service, "offline.enqueue", copy(command).put("siteKey", "unrelated"));
        reject(service, "offline.status", copy(selected).put("cid", cid + 1));
        reject(service, "offline.status", copy(selected).put("taskId", 1));
        reject(service, "offline.status", copy(selected).put("taskId", "1"));
        reject(service, "offline.status", copy(selected).put("androidId", 1));
        reject(service, "offline.delete", copy(selected).put("path", "/invalid").put("confirm", true));
        for (String action : new String[]{"offline.cancel", "offline.retry", "offline.delete"}) {
            reject(service, action, copy(selected));
            reject(service, action, copy(selected).put("confirm", false));
            reject(service, action, copy(selected).put("confirm", "true"));
        }
        JSONObject list = service.execute("offline.list", new JSONObject().put("cid", cid));
        if (!list.getBoolean("supported") || list.getBoolean("canPause") || list.getBoolean("canResume")
                || list.getJSONArray("items").length() != 1
                || !id.equals(list.getJSONArray("items").getJSONObject(0).getString("taskId")))
            throw new AssertionError("task ownership or capabilities changed after rejected request");
    }

    private static JSONObject copy(JSONObject source) throws Exception {
        return new JSONObject(source.toString());
    }

    private static void reject(NativeAppService service, String action, JSONObject params) throws Exception {
        try {
            service.execute(action, params);
            throw new AssertionError("unexpected success: " + action);
        } catch (IllegalArgumentException expected) {
            // Boundary rejection must happen before enqueueing, removing or retrying a task.
        }
    }
}
