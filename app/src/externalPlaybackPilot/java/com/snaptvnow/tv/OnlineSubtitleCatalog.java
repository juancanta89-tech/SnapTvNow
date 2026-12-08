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
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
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

    record Language(String code, String label) {}

    record Track(long fileId, String language, String label) {}

    record TrackPage(List<Track> tracks, boolean hasMore) {}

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

    static List<Language> findLanguages(String id, int season, int episode) throws IOException, JSONException {
        JSONObject lookup = new JSONObject().put("limit", 1);
        if (episode > 0) {
            JSONObject firstPage = call("search_subtitles", trackQuery(id, season, episode).put("per_page", 1), null);
            JSONArray matches = firstPage.getJSONArray("results");
            if (matches.length() == 0) return Collections.emptyList();
            JSONObject match = matches.getJSONObject(0).optJSONObject("feature");
            long featureId = match == null ? 0 : match.optLong("feature_id");
            if (featureId <= 0) return findLanguagesInResults(id, season, episode);
            lookup.put("type", "episode").put("feature_id", featureId);
        } else {
            lookup.put("type", "movie").put("imdb_id", id);
        }
        JSONArray features = call("search_features", lookup, null).getJSONArray("features");
        JSONObject feature = features.optJSONObject(0);
        List<Language> languages = readLanguages(feature == null ? null : feature.optJSONObject("subtitles_by_language"));
        return languages.isEmpty() ? findLanguagesInResults(id, season, episode) : languages;
    }

    private static List<Language> findLanguagesInResults(String id, int season, int episode) throws IOException, JSONException {
        JSONObject available = new JSONObject();
        JSONObject arguments = trackQuery(id, season, episode).put("per_page", 100);
        int totalPages;
        int page = 1;
        do {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Subtitle search cancelled");
            JSONObject response = call("search_subtitles", arguments.put("page", page), null);
            JSONArray tracks = response.getJSONArray("results");
            for (int i = 0; i < tracks.length(); i++) {
                JSONObject track = tracks.optJSONObject(i);
                if (track != null) available.put(track.optString("language"), 1);
            }
            totalPages = response.optInt("total_pages", 1);
        } while (++page <= Math.min(totalPages, 1000));
        return readLanguages(available);
    }

    static List<Language> readLanguages(JSONObject counts) {
        List<Language> languages = new ArrayList<>();
        if (counts == null) return languages;
        Set<String> listed = new HashSet<>();
        for (Iterator<String> keys = counts.keys(); keys.hasNext(); ) {
            String key = keys.next();
            String code = key.toLowerCase(Locale.ROOT);
            if (counts.optInt(key) > 0 && code.matches("[a-z]{2,3}(-[a-z]{2,4})?") && listed.add(code)) {
                languages.add(new Language(code, languageName(code)));
            }
        }
        Collator names = Collator.getInstance(SPANISH);
        Collections.sort(languages, (left, right) -> {
            int priority = Integer.compare(languagePriority(left.code()), languagePriority(right.code()));
            return priority == 0 ? names.compare(left.label(), right.label()) : priority;
        });
        return languages;
    }

    private static int languagePriority(String code) {
        return switch (code) {
            case "es" -> 0;
            case "ea" -> 1;
            case "sp" -> 2;
            case "en" -> 3;
            default -> 4;
        };
    }

    private static String languageName(String code) {
        String name = switch (code) {
            case "ea" -> "Español latino";
            case "sp" -> "Español de España";
            case "zh-ca" -> "Chino cantonés";
            case "zh-cn" -> "Chino simplificado";
            case "zh-tw" -> "Chino tradicional";
            case "ze" -> "Chino bilingüe";
            case "pm" -> "Portugués de Mozambique";
            default -> Locale.forLanguageTag(code).getDisplayName(SPANISH);
        };
        return name.isEmpty() ? code : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    static TrackPage findTracks(String id, int season, int episode, Language language, int page)
            throws IOException, JSONException {
        JSONObject arguments = trackQuery(id, season, episode).put("per_page", 30).put("page", page)
                .put("languages", new JSONArray().put(language.code()));
        JSONObject response = call("search_subtitles", arguments, null);
        return new TrackPage(readTracks(response), page < response.optInt("total_pages", 1));
    }

    private static JSONObject trackQuery(String id, int season, int episode) throws JSONException {
        JSONObject arguments = new JSONObject().put("imdb_id", id).put("type", episode > 0 ? "episode" : "movie");
        if (episode > 0) arguments.put("season_number", season).put("episode_number", episode);
        return arguments;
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
            String code = entry.optString("language").toLowerCase(Locale.ROOT);
            String tag = switch (code) {
                case "ea" -> "es-419";
                case "sp" -> "es-ES";
                case "pm" -> "pt-MZ";
                case "zh-ca" -> "yue";
                case "ze" -> "zh";
                default -> Locale.forLanguageTag(code).toLanguageTag();
            };
            String detail = entry.optString("release").replace('\n', ' ').trim();
            if (detail.isEmpty()) detail = "Versión " + (i + 1);
            if (entry.optBoolean("foreign_parts_only")) detail += " · Solo diálogos en otro idioma";
            if (entry.optBoolean("hearing_impaired")) detail += " · Incluye sonidos (CC)";
            tracks.add(new Track(id, tag, languageName(code) + " · " + detail));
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
