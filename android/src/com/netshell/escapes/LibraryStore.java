package com.netshell.escapes;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** The wallpaper library on disk and the small preferences shared with the live wallpaper. */
final class LibraryStore {

    static final String CATALOG_URL =
            "https://raw.githubusercontent.com/theskysanctum/netshell-escapes-android/main/library/catalog.json";
    static final String ALLOWED_PREFIX =
            "https://raw.githubusercontent.com/theskysanctum/netshell-escapes-android/";

    private static final String PREFS = "escapes";
    private static final String KEY_CATALOG = "catalog";
    private static final String KEY_SELECTED = "selected";

    private final Context context;

    LibraryStore(Context context) {
        this.context = context.getApplicationContext();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    File wallpaperDir() {
        File dir = new File(context.getFilesDir(), "wallpapers");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    static boolean validId(String id) {
        return id != null && id.matches("^[a-z0-9-]{1,60}$");
    }

    private File fileFor(String id, String kind) {
        if (!validId(id)) {
            return null;
        }
        String ext = "video".equals(kind) ? ".mp4" : ".html";
        return new File(wallpaperDir(), id + ext);
    }

    File findFileForId(String id) {
        File html = fileFor(id, "html");
        if (html != null && html.isFile() && html.length() > 0) {
            return html;
        }
        File video = fileFor(id, "video");
        if (video != null && video.isFile() && video.length() > 0) {
            return video;
        }
        return null;
    }

    String cachedCatalog() {
        return prefs().getString(KEY_CATALOG, "");
    }

    String fetchCatalog() throws IOException {
        HttpURLConnection connection = open(CATALOG_URL);
        try {
            InputStream in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            in.close();
            String text = new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
            if (!text.startsWith("{")) {
                throw new IOException("The library list is not valid.");
            }
            new JSONObject(text);
            prefs().edit().putString(KEY_CATALOG, text).apply();
            return text;
        } catch (org.json.JSONException error) {
            throw new IOException("The library list is not valid.");
        } finally {
            connection.disconnect();
        }
    }

    void download(String id, String kind, String url) throws IOException {
        if (!validId(id) || !("html".equals(kind) || "video".equals(kind))) {
            throw new IOException("Unknown wallpaper.");
        }
        if (url == null || !url.startsWith(ALLOWED_PREFIX)) {
            throw new IOException("The wallpaper address is not allowed.");
        }
        File target = fileFor(id, kind);
        if (target == null) {
            throw new IOException("Unknown wallpaper.");
        }
        File temp = new File(target.getPath() + ".part");
        HttpURLConnection connection = open(url);
        try {
            InputStream in = connection.getInputStream();
            FileOutputStream out = new FileOutputStream(temp);
            byte[] buffer = new byte[16384];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            out.close();
            in.close();
        } finally {
            connection.disconnect();
        }
        if (temp.length() == 0) {
            temp.delete();
            throw new IOException("The download was empty.");
        }
        if (target.exists()) {
            target.delete();
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            throw new IOException("Could not save the wallpaper.");
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "NetShellEscapes");
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            connection.disconnect();
            throw new IOException("Server returned " + code + ".");
        }
        return connection;
    }

    String selectedId() {
        String id = prefs().getString(KEY_SELECTED, "");
        return validId(id) ? id : "";
    }

    void setSelected(String id) {
        String clean = validId(id) ? id : "";
        prefs().edit().putString(KEY_SELECTED, clean).apply();
    }

    boolean deleteDownload(String id) {
        if (!validId(id)) {
            return false;
        }
        boolean removed = false;
        for (String kind : new String[]{"html", "video"}) {
            File file = fileFor(id, kind);
            if (file != null && file.exists()) {
                removed = file.delete() || removed;
            }
        }
        if (id.equals(selectedId()) && findFileForId(id) == null) {
            setSelected("");
        }
        return removed;
    }

    String stateJson() {
        try {
            JSONObject state = new JSONObject();
            state.put("selected", selectedId());
            JSONArray downloaded = new JSONArray();
            File[] files = wallpaperDir().listFiles();
            if (files != null) {
                for (File file : files) {
                    String name = file.getName();
                    if (name.endsWith(".part")) {
                        continue;
                    }
                    String kind;
                    String id;
                    if (name.endsWith(".mp4")) {
                        kind = "video";
                        id = name.substring(0, name.length() - 4);
                    } else if (name.endsWith(".html")) {
                        kind = "html";
                        id = name.substring(0, name.length() - 5);
                    } else {
                        continue;
                    }
                    if (!validId(id)) {
                        continue;
                    }
                    JSONObject item = new JSONObject();
                    item.put("id", id);
                    item.put("kind", kind);
                    item.put("bytes", file.length());
                    downloaded.put(item);
                }
            }
            state.put("downloaded", downloaded);
            return state.toString();
        } catch (Exception error) {
            return "{\"selected\":\"\",\"downloaded\":[]}";
        }
    }
}
