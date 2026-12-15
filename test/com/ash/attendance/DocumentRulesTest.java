package com.ash.attendance;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class DocumentRulesTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        ++checks;
    }

    private static void archive(File file, String... entries) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
                zip.closeEntry();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        check("a_b_.pdf".equals(DocumentRules.cleanName("a/b\u202E.pdf ")), "strip path and direction control");
        check("download".equals(DocumentRules.cleanName("..")), "no parent path");
        check(DocumentRules.cleanName("x".repeat(180) + ".pdf").endsWith(".pdf"), "preserve extension");
        check(DocumentRules.accepts("report.PDF", "application/octet-stream"), "generic PDF");
        check(!DocumentRules.accepts("report.PDF", "text/html"), "HTML disguised as PDF");
        check(!DocumentRules.accepts("report.pdf.apk", "application/octet-stream"), "installer");
        check(!DocumentRules.accepts("resume.docm", "application/octet-stream"), "macro-enabled extension");
        check(!DocumentRules.accepts("test.svg", "image/svg+xml"), "active vector");
        File file = Files.createTempFile("document-rules-", ".tmp").toFile();
        try {
            check(!DocumentRules.valid(file, "empty.pdf"), "empty");
            Files.writeString(file.toPath(), "<html>Sign in</html>");
            check(!DocumentRules.valid(file, "file.pdf"), "auth page");
            check(!DocumentRules.valid(file, "file.txt"), "HTML as text");
            byte[] pdf = "%PDF-1.7\nexample\n%%EOF".getBytes(StandardCharsets.US_ASCII);
            Files.write(file.toPath(), pdf);
            check(DocumentRules.valid(file, "test.pdf"), "valid PDF header");
            check(!DocumentRules.valid(file, "test.jpg"), "wrong image");
            MessageDigest digest = DocumentRules.digest();
            digest.update(pdf);
            String key = DocumentRules.key(digest);
            String tmp = "portal-download-12345.tmp";
            check(DocumentRules.pending(tmp, "notes.pdf", key, pdf.length), "pending export");
            check(!DocumentRules.pending("../" + tmp, "notes.pdf", key, pdf.length), "pending path escape");
            check(!DocumentRules.pending(tmp, "notes.apk", key, pdf.length), "pending wrong type");
            check(!DocumentRules.pending(tmp, "notes.pdf", "invalid", pdf.length), "pending invalid key");
            check(!DocumentRules.pending(tmp, "notes.pdf", key, 0), "pending no bytes");
            check(DocumentRules.matches(new ByteArrayInputStream(pdf), pdf.length, key), "exact copy");
            check(!DocumentRules.matches(new ByteArrayInputStream(pdf), pdf.length - 1, key), "oversize");
            check(!DocumentRules.matches(new ByteArrayInputStream(pdf), pdf.length + 1, key), "truncated");
            pdf[8] ^= 1;
            check(!DocumentRules.matches(new ByteArrayInputStream(pdf), pdf.length, key), "changed content");
            archive(file, "AndroidManifest.xml", "classes.dex");
            check(!DocumentRules.valid(file, "notes.zip"), "installer archive");
            archive(file, "notes.txt");
            check(DocumentRules.valid(file, "notes.zip"), "regular archive");
            check(!DocumentRules.valid(file, "notes.docx"), "wrong archive");
            archive(file, "[Content_Types].xml", "word/document.xml");
            check(DocumentRules.valid(file, "notes.docx"), "office archive");
            archive(file, "[Content_Types].xml", "word/document.xml", "word/vbaProject.bin");
            check(!DocumentRules.valid(file, "notes.docx"), "macro payload");
        } finally {
            Files.deleteIfExists(file.toPath());
        }
        System.out.println(checks + " document checks passed");
    }
}
