package com.ash.attendance;

import android.util.Base64;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/** Receives an AUMS resource in chunks from a content-script fetch, then offers the file to the downloader. */
final class AumsSave {
    private static final int MAX = 40 * 1024 * 1024;
    private final BrowserActivity activity;
    private String id;
    private String name;
    private String mime;
    private File file;
    private FileOutputStream out;
    private int size;
    private int written;

    AumsSave(BrowserActivity activity) { this.activity = activity; }

    String handle(JSONObject message) {
        String type = message.optString("type");
        try {
            if ("aumsSaveStart".equals(type)) return start(message);
            if ("aumsSaveChunk".equals(type)) return chunk(message);
            if ("aumsSaveEnd".equals(type)) return end(message);
        } catch (Exception e) {
            abort();
            return "Could not save this file";
        }
        return "unknown";
    }

    private String start(JSONObject message) throws Exception {
        abort();
        id = message.optString("id");
        name = DocumentRules.cleanName(message.optString("name"));
        mime = message.optString("mime");
        size = message.optInt("size");
        if (id.isEmpty() || size <= 0 || size > MAX) return "This file cannot be saved";
        if (DocumentRules.type(name).isEmpty()) {
            String ext = extension(mime);
            if (!ext.isEmpty()) name = DocumentRules.cleanName(name + ext);
        }
        if (mime == null || mime.isEmpty() || "application/octet-stream".equals(mime))
            mime = DocumentRules.type(name);
        file = new File(activity.getCacheDir(), "aums-save.tmp");
        out = new FileOutputStream(file);
        written = 0;
        return "ok";
    }

    private String chunk(JSONObject message) throws Exception {
        if (out == null || !id.equals(message.optString("id"))) return "no save in progress";
        byte[] data = Base64.decode(message.optString("data"), Base64.DEFAULT);
        if (written + data.length > size || written + data.length > MAX) {
            abort();
            return "This file cannot be saved";
        }
        out.write(data);
        written += data.length;
        return "ok";
    }

    private String end(JSONObject message) throws Exception {
        if (out == null || !id.equals(message.optString("id"))) return "no save in progress";
        out.close();
        out = null;
        if (written != size || !file.isFile()) {
            abort();
            return "The download was incomplete";
        }
        File ready = file;
        String savedName = name, savedMime = mime;
        file = null;
        id = null;
        activity.runOnUiThread(() -> activity.downloads().receiveAsk(open(ready), savedName, savedMime));
        return "ok";
    }

    private static FileInputStream open(File file) {
        try { return new FileInputStream(file); }
        catch (Exception e) { return null; }
    }

    private void abort() {
        try { if (out != null) out.close(); } catch (Exception ignored) { }
        out = null;
        if (file != null) file.delete();
        file = null;
        id = null;
    }

    private static String extension(String mime) {
        if (mime == null) return "";
        String m = mime.toLowerCase();
        if (m.contains("pdf")) return ".pdf";
        if (m.contains("png")) return ".png";
        if (m.contains("jpeg") || m.contains("jpg")) return ".jpg";
        if (m.contains("gif")) return ".gif";
        if (m.contains("webp")) return ".webp";
        if (m.contains("zip")) return ".zip";
        if (m.contains("wordprocessingml")) return ".docx";
        if (m.contains("presentationml")) return ".pptx";
        if (m.contains("spreadsheetml")) return ".xlsx";
        if (m.contains("msword")) return ".doc";
        if (m.contains("ms-powerpoint")) return ".ppt";
        if (m.contains("ms-excel")) return ".xls";
        if (m.contains("mp4")) return ".mp4";
        if (m.contains("mpeg") || m.contains("mp3")) return ".mp3";
        if (m.contains("plain")) return ".txt";
        return "";
    }
}
