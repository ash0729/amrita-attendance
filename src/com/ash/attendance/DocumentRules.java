package com.ash.attendance;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.zip.ZipFile;

/** The app never renders downloaded content. Only recognized files go to an Android chooser. */
final class DocumentRules {
    private DocumentRules() {}
    static final long MAX_BYTES = 256L * 1024 * 1024;

    static boolean pending(String path, String name, String key, long size) {
        return path.matches("portal-download-[A-Za-z0-9_-]+[.]tmp")
                && key.matches("[A-Za-z0-9_-]{43}") && size > 0 && size <= MAX_BYTES
                && cleanName(name).equals(name) && !type(name).isEmpty();
    }

    static String cleanName(String raw) {
        String clean = raw == null ? "" : raw.replaceAll("[\\p{Cntrl}\\p{Cf}\\\\/:*?\"<>|]", "_").trim();
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) return "download";
        int dot = clean.lastIndexOf('.');
        if (clean.length() > 100) {
            String ext = dot > 85 && clean.length() - dot <= 15 ? clean.substring(dot) : "";
            clean = clean.substring(0, 85) + ext;
        }
        return clean;
    }

    static String type(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return "";
        return switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "pdf" -> "application/pdf";
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "txt" -> "text/plain";
            case "csv" -> "text/csv";
            case "zip" -> "application/zip";
            case "doc" -> "application/msword";
            case "ppt" -> "application/vnd.ms-powerpoint";
            case "xls" -> "application/vnd.ms-excel";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "mp4" -> "video/mp4";
            case "mp3" -> "audio/mpeg";
            default -> "";
        };
    }

    static boolean accepts(String name, String declared) {
        String type = type(name);
        if (type.isEmpty()) return false;
        return type.equals(declared) || "application/octet-stream".equals(declared)
                || ("text/csv".equals(type) && ("text/plain".equals(declared) || "application/vnd.ms-excel".equals(declared)))
                || ("application/zip".equals(type) && "application/x-zip-compressed".equals(declared));
    }

    private static boolean starts(byte[] b, int... bytes) {
        if (b.length < bytes.length) return false;
        for (int i = 0; i < bytes.length; ++i) if ((b[i] & 255) != bytes[i]) return false;
        return true;
    }

    static boolean valid(File file, String name) throws IOException {
        if (file.length() <= 0 || file.length() > MAX_BYTES) return false;
        byte[] head = new byte[(int) Math.min(file.length(), 1024)];
        try (java.io.DataInputStream in = new java.io.DataInputStream(new FileInputStream(file))) {
            in.readFully(head);
        }
        String header = new String(head, StandardCharsets.ISO_8859_1);
        String type = type(name);
        if (type.equals("application/zip") || type.contains("openxmlformats")) {
            if (!header.startsWith("PK")) return false;
            try (ZipFile zip = new ZipFile(file)) {
                if (zip.getEntry("AndroidManifest.xml") != null || zip.getEntry("classes.dex") != null) return false;
                if (type.equals("application/zip")) return true;
                String part = type.contains("wordprocessing") ? "word/document.xml"
                        : type.contains("spreadsheet") ? "xl/workbook.xml" : "ppt/presentation.xml";
                return zip.getEntry("[Content_Types].xml") != null && zip.getEntry(part) != null
                        && zip.getEntry(part.substring(0, part.indexOf('/')) + "/vbaProject.bin") == null;
            }
        }
        return switch (type) {
            case "application/pdf" -> header.startsWith("%PDF-");
            case "image/jpeg" -> starts(head, 255, 216, 255);
            case "image/png" -> starts(head, 137, 80, 78, 71, 13, 10, 26, 10);
            case "image/gif" -> header.startsWith("GIF87a") || header.startsWith("GIF89a");
            case "image/webp" -> header.startsWith("RIFF") && header.startsWith("WEBP", 8);
            case "text/plain", "text/csv" -> !header.contains("\0") && !header.trim().startsWith("<")
                    && !header.startsWith("MZ") && !header.startsWith("#!") && !header.startsWith("PK");
            case "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint" ->
                    starts(head, 208, 207, 17, 224, 161, 177, 26, 225);
            case "video/mp4" -> header.startsWith("ftyp", 4);
            case "audio/mpeg" -> header.startsWith("ID3")
                    || (head.length > 1 && head[0] == (byte)255 && (head[1] & 224) == 224);
            default -> false;
        };
    }

    static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static String key(MessageDigest digest) {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest());
    }

    static boolean matches(InputStream stream, long size, String key) throws IOException {
        if (stream == null || size <= 0 || size > MAX_BYTES) return false;
        MessageDigest digest = digest();
        byte[] buffer = new byte[64 * 1024];
        long count = 0;
        for (int n; (n = stream.read(buffer)) != -1; ) {
            if ((count += n) > size) return false;
            digest.update(buffer, 0, n);
        }
        return count == size && key(digest).equals(key);
    }
}
