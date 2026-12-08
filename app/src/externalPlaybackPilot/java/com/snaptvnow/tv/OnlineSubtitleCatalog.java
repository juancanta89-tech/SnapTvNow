package com.snaptvnow.tv;

import android.net.Uri;

import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

@UnstableApi
final class OnlineSubtitleCatalog {
    private static final String SUBTITLES = "https://opensubtitles-v3.strem.io";
    private static final String METADATA = "https://v3-cinemeta.strem.io";
    private static final int LIMIT_BYTES = 2_000_000;
    private static final Locale SPANISH = Locale.forLanguageTag("es");

    record Title(String id, String name, String year) {
        String label() { return year.isEmpty() ? name : name + " · " + year; }
    }

    record Track(String address, String language, String label) {}

    record FileTrack(Uri uri, String mime, String language, String label) {}

    static List<Title> findTitles(String title, boolean series) throws IOException, JSONException {
        String type = series ? "series" : "movie";
        if (title.matches("tt[0-9]{7,12}")) return Collections.singletonList(new Title(title, title, ""));
        JSONObject response = json(METADATA + "/catalog/" + type + "/top/search=" + Uri.encode(title) + ".json");
        JSONArray entries = response.optJSONArray("metas");
        List<Title> titles = new ArrayList<>();
        if (entries != null) for (int i = 0; i < entries.length() && titles.size() < 10; i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            String id = entry.optString("imdb_id", entry.optString("id"));
            String name = entry.optString("name").trim();
            if (id.matches("tt[0-9]{7,12}") && !name.isEmpty()) {
                titles.add(new Title(id, name, entry.optString("releaseInfo", entry.optString("year"))));
            }
        }
        return titles;
    }

    static List<Track> findTracks(String id, int season, int episode) throws IOException, JSONException {
        boolean series = episode > 0;
        String video = series ? id + ":" + season + ":" + episode : id;
        JSONObject response = json(SUBTITLES + "/subtitles/" + (series ? "series/" : "movie/") + video + ".json");
        return readTracks(response);
    }

    static List<Track> readTracks(JSONObject response) {
        JSONArray entries = response.optJSONArray("subtitles");
        List<Track> preferred = new ArrayList<>();
        List<Track> other = new ArrayList<>();
        if (entries == null) return preferred;
        for (int i = 0; i < entries.length() && i < 450; i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            String url = entry.optString("url");
            if (!isHttps(url)) continue;
            String language = entry.optString("lang").toLowerCase(Locale.ROOT).replace('_', '-');
            boolean spanish = language.equals("spa") || language.equals("spl")
                    || language.equals("es") || language.startsWith("es-");
            boolean english = language.equals("eng") || language.equals("en") || language.startsWith("en-");
            String name = spanish ? (language.equals("spl") || language.startsWith("es-419") ? "Español latino" : "Español")
                    : english ? "Inglés" : Locale.forLanguageTag(language).getDisplayLanguage(SPANISH);
            if (name.isEmpty()) name = language.isEmpty() ? "Otro idioma" : language;
            String detail = entry.optString("label").replace('\n', ' ').trim();
            List<Track> group = spanish || english ? preferred : other;
            if (group.size() >= 30) continue;
            group.add(new Track(url, spanish ? "es" : english ? "en" : language,
                    name + " · " + (detail.isEmpty() ? "Versión " + (i + 1) : detail)));
        }
        Collections.sort(preferred, (a, b) -> Boolean.compare(!"es".equals(a.language()), !"es".equals(b.language())));
        preferred.addAll(other);
        return preferred;
    }

    static FileTrack fetchTrack(Track track, File cache) throws IOException {
        byte[] data = fetch(track.address(), "text/plain, text/vtt, application/x-subrip, */*");
        String contents = new String(data, StandardCharsets.UTF_8);
        if (contents.startsWith("\uFEFF")) contents = contents.substring(1);
        String start = contents.trim();
        boolean vtt = start.startsWith("WEBVTT");
        if (!vtt && !start.matches("(?s)^\\d+\\s*\\R\\d{1,3}:\\d{2}:\\d{2}[,.]\\d{3}\\s*-->.*")) {
            throw new IOException("Unrecognized subtitle format");
        }
        File file = File.createTempFile("snaptv-caption-", vtt ? ".vtt" : ".srt", cache);
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(contents.getBytes(StandardCharsets.UTF_8));
        } catch (IOException failure) {
            file.delete();
            throw failure;
        }
        return new FileTrack(Uri.fromFile(file), vtt ? MimeTypes.TEXT_VTT : MimeTypes.APPLICATION_SUBRIP,
                track.language(), track.label());
    }

    private static JSONObject json(String address) throws IOException, JSONException {
        return new JSONObject(new String(fetch(address, "application/json"), StandardCharsets.UTF_8));
    }

    private static byte[] fetch(String address, String accept) throws IOException {
        for (int redirects = 0; redirects < 4; redirects++) {
            if (!isHttps(address)) throw new IOException("Invalid subtitle address");
            URL target = new URL(address);
            HttpsURLConnection connection = (HttpsURLConnection) target.openConnection();
            connection.setConnectTimeout(7_000);
            connection.setReadTimeout(7_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", accept);
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing redirect location");
                    address = new URL(target, location).toString();
                    continue;
                }
                if (status != 200) throw new IOException("Subtitle provider status " + status);
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    for (int size; (size = input.read(buffer)) != -1; ) {
                        if (output.size() + size > LIMIT_BYTES) throw new IOException("Subtitle response too large");
                        output.write(buffer, 0, size);
                    }
                    return output.toByteArray();
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many subtitle redirects");
    }

    private static boolean isHttps(String address) {
        Uri url = Uri.parse(address);
        return "https".equals(url.getScheme()) && url.getHost() != null && url.getUserInfo() == null;
    }
}
