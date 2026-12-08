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
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.net.ssl.HttpsURLConnection;

@UnstableApi
final class OnlineSubtitleCatalog {
    private static final String ENDPOINT = "https://mcp.opensubtitles.com/mcp";
    private static final int LIMIT_BYTES = 2_000_000;
    private static final Locale SPANISH = Locale.forLanguageTag("es");

    record Title(String id, String name, int year) {
        String label() { return year == 0 ? name : name + " · " + year; }
    }

    record Track(long fileId, String language, String label) {}

    record FileTrack(Uri uri, String mime, String language, String label) {}

    static final class DownloadAuthorizationRequired extends IOException {
        DownloadAuthorizationRequired() { super("OpenSubtitles download authorization required"); }
    }

    static List<Title> findTitles(String title, boolean series) throws IOException, JSONException {
        if (title.matches("tt[0-9]{7,10}")) return Collections.singletonList(new Title(title, title, 0));
        JSONObject response = call("search_features", new JSONObject().put("query", title)
                .put("type", series ? "tvshow" : "movie").put("limit", 10), null);
        JSONArray entries = response.getJSONArray("features");
        List<Title> titles = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            long id = entry.optLong("imdb_id");
            String name = entry.optString("title").trim();
            if (id > 0 && !name.isEmpty()) {
                titles.add(new Title(String.format(Locale.ROOT, "tt%07d", id), name, entry.optInt("year")));
            }
        }
        return titles;
    }

    static List<Track> findTracks(String id, int season, int episode) throws IOException, JSONException {
        JSONObject arguments = new JSONObject().put("imdb_id", id).put("per_page", 30)
                .put("languages", new JSONArray().put("es").put("ea").put("sp"))
                .put("type", episode > 0 ? "episode" : "movie").put("foreign_parts_only", "exclude");
        if (episode > 0) arguments.put("season_number", season).put("episode_number", episode);
        return readTracks(call("search_subtitles", arguments, null));
    }

    static List<Track> readTracks(JSONObject response) throws JSONException {
        JSONArray entries = response.getJSONArray("results");
        List<Track> tracks = new ArrayList<>();
        Set<Long> listed = new HashSet<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            long id = entry.optLong("file_id");
            if (id <= 0 || !listed.add(id)) continue;
            String name = switch (entry.optString("language")) {
                case "ea" -> "Español latino";
                case "sp" -> "Español de España";
                default -> "Español";
            };
            String detail = entry.optString("release").replace('\n', ' ').trim();
            tracks.add(new Track(id, "es", name + " · " + (detail.isEmpty() ? "Versión " + (i + 1) : detail)));
        }
        return tracks;
    }

    static FileTrack fetchTrack(Track track, File cache, String apiKey) throws IOException, JSONException {
        JSONObject response = call("download_subtitle", new JSONObject().put("file_id", track.fileId())
                .put("sub_format", "srt").put("delivery", "content"), apiKey);
        return cacheTrack(response, track, cache);
    }

    static FileTrack cacheTrack(JSONObject response, Track track, File cache) throws IOException, JSONException {
        if (response.optBoolean("truncated")) throw new IOException("Incomplete subtitle");
        String contents = response.getString("content");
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

    private static JSONObject call(String name, JSONObject arguments, String apiKey) throws IOException, JSONException {
        JSONObject params = new JSONObject().put("name", name).put("arguments", arguments);
        byte[] body = new JSONObject().put("jsonrpc", "2.0").put("id", 1)
                .put("method", "tools/call").put("params", params).toString().getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection connection = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
        connection.setRequestMethod("POST");
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(10_000);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "application/json, text/event-stream");
        connection.setRequestProperty("MCP-Protocol-Version", "2025-03-26");
        connection.setRequestProperty("User-Agent", "SNAPTVNOWSubtitlePilot/1.0");
        if (apiKey != null) connection.setRequestProperty("Api-Key", apiKey);
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(body.length);
        try {
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            if (apiKey != null && (status == 401 || status == 403)) throw new DownloadAuthorizationRequired();
            if (status != 200) throw new IOException("OpenSubtitles HTTP " + status);
            try (InputStream input = connection.getInputStream()) {
                return readReply(readContent(input), connection.getContentType());
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String readContent(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int size; (size = input.read(buffer)) != -1; ) {
            if (output.size() + size > LIMIT_BYTES) throw new IOException("OpenSubtitles response too large");
            output.write(buffer, 0, size);
        }
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }

    static JSONObject readReply(String content, String type) throws IOException, JSONException {
        if (type != null && type.startsWith("text/event-stream")) {
            StringBuilder event = new StringBuilder();
            for (String line : content.split("\\r?\\n", -1)) {
                if (line.startsWith("data:")) {
                    if (event.length() > 0) event.append('\n');
                    event.append(line.substring(5).trim());
                } else if (line.isEmpty() && event.length() > 0) {
                    JSONObject reply = new JSONObject(event.toString());
                    if (reply.optInt("id", -1) == 1) return unwrap(reply);
                    event.setLength(0);
                }
            }
            throw new IOException("Missing OpenSubtitles reply");
        }
        return unwrap(new JSONObject(content));
    }

    private static JSONObject unwrap(JSONObject reply) throws IOException, JSONException {
        JSONObject result = reply.optJSONObject("result");
        if (result == null) throw new IOException("OpenSubtitles request failed");
        if (result.optBoolean("isError")) {
            JSONArray errors = result.optJSONArray("content");
            JSONObject first = errors == null ? null : errors.optJSONObject(0);
            String message = first == null ? "" : first.optString("text").toLowerCase(Locale.ROOT);
            if (message.contains("needs your opensubtitles login") || message.contains("api key is invalid")
                    || message.contains("invalid credentials") || message.contains("unauthorized")) {
                throw new DownloadAuthorizationRequired();
            }
            throw new IOException("OpenSubtitles could not complete the request");
        }
        return result.getJSONObject("structuredContent");
    }
}
