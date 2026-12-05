package com.nexora.ai.files;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Xml;

import com.nexora.ai.model.FileAttachment;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class FileProcessor {
    private static final int MAX_TEXT_CHARS = 32000;
    private static final int MAX_IMAGE_DIM = 1024;
    private static final int MAX_PDF_BYTES = 4 * 1024 * 1024; // 4 MB limit for 2GB RAM safety

    public static FileAttachment processUri(Context context, Uri uri) throws Exception {
        ContentResolver cr = context.getContentResolver();
        FileAttachment att = new FileAttachment();
        att.uriString = uri.toString();
        att.mimeType = cr.getType(uri);
        if (att.mimeType == null) att.mimeType = "application/octet-stream";

        try (Cursor c = cr.query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIdx = c.getColumnIndex(OpenableColumns.SIZE);
                if (nameIdx >= 0) att.displayName = c.getString(nameIdx);
                if (sizeIdx >= 0) att.sizeBytes = c.getLong(sizeIdx);
            }
        }
        if (att.displayName == null) att.displayName = "lampiran";

        String lower = att.displayName.toLowerCase();
        if (att.mimeType.startsWith("image/") || lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            att.isImage = true;
            att.base64Data = encodeDownsampledImage(cr, uri);
            att.extractedText = "[Gambar: " + att.displayName + "]";
        } else if ("application/pdf".equals(att.mimeType) || lower.endsWith(".pdf")) {
            att.isPdf = true;
            int pages = countPdfPages(cr, uri);
            att.extractedText = "[Dokumen PDF: " + att.displayName + ", " + pages + " halaman]";
            if (att.sizeBytes <= MAX_PDF_BYTES) {
                att.base64Data = readBytesAsBase64(cr, uri);
            }
        } else if (lower.endsWith(".docx")) {
            att.extractedText = extractDocxText(cr, uri);
        } else if (lower.endsWith(".zip")) {
            att.extractedText = inspectZipArchive(cr, uri);
        } else {
            // TXT, JSON, XML, Java, JS, Kotlin, C++, Python, etc.
            att.extractedText = readTextSafe(cr, uri);
        }
        att.createdAt = System.currentTimeMillis();
        return att;
    }

    private static String readTextSafe(ContentResolver cr, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = cr.openInputStream(uri);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1) {
                int remaining = MAX_TEXT_CHARS - sb.length();
                if (remaining <= 0) {
                    sb.append("\n... [terpotong untuk efisiensi memori]");
                    break;
                }
                sb.append(buf, 0, Math.min(n, remaining));
            }
        }
        return sb.toString();
    }

    private static String extractDocxText(ContentResolver cr, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = cr.openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    XmlPullParser parser = Xml.newPullParser();
                    parser.setInput(zis, "UTF-8");
                    int event = parser.getEventType();
                    while (event != XmlPullParser.END_DOCUMENT && sb.length() < MAX_TEXT_CHARS) {
                        if (event == XmlPullParser.TEXT) {
                            sb.append(parser.getText());
                        } else if (event == XmlPullParser.END_TAG && "p".equals(parser.getName())) {
                            sb.append("\n");
                        }
                        event = parser.next();
                    }
                    break;
                }
            }
        }
        return sb.length() == 0 ? "[DOCX kosong atau tidak terbaca]" : sb.toString().trim();
    }

    private static String inspectZipArchive(ContentResolver cr, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder("Daftar file kode/header di arsip ZIP:\n");
        int shown = 0;
        int totalEntries = 0;
        try (InputStream is = cr.openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                totalEntries++;
                String n = entry.getName().toLowerCase();
                boolean isCode = n.endsWith(".h") || n.endsWith(".hpp") || n.endsWith(".c") || n.endsWith(".cpp")
                        || n.endsWith(".java") || n.endsWith(".kt") || n.endsWith(".js") || n.endsWith(".py")
                        || n.endsWith(".mk") || n.endsWith(".md") || n.endsWith(".txt") || n.endsWith("cmakelists.txt");
                if (isCode && shown < 200) {
                    sb.append("- ").append(entry.getName()).append("\n");
                    shown++;
                }
            }
        }
        sb.append("\nTotal file di ZIP: ").append(totalEntries).append(", file kode/header ditampilkan: ").append(shown);
        return sb.toString();
    }

    private static int countPdfPages(ContentResolver cr, Uri uri) {
        try (ParcelFileDescriptor pfd = cr.openFileDescriptor(uri, "r")) {
            if (pfd == null) return 0;
            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                return renderer.getPageCount();
            }
        } catch (Exception e) {
            return 0;
        }
    }

    private static String encodeDownsampledImage(ContentResolver cr, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = cr.openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }

        int sample = 1;
        while ((bounds.outWidth / sample) > MAX_IMAGE_DIM || (bounds.outHeight / sample) > MAX_IMAGE_DIM) {
            sample *= 2;
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream is = cr.openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(is, null, opts);
        }
        if (bmp == null) throw new IllegalArgumentException("Gagal membaca gambar");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos);
        bmp.recycle();
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
    }

    private static String readBytesAsBase64(ContentResolver cr, Uri uri) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (InputStream is = cr.openInputStream(uri)) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
        }
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
    }
}
