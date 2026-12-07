import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Embedded Java HTTP server for Typing Speed Racer.
 * Serves static frontend assets and RESTful JSON APIs on localhost:8080.
 */
public class MainServer {

    private static final int DEFAULT_PORT = 8080;
    private static final String PUBLIC_DIR = "public";
    private static final String LEADERBOARD_FILE = "leaderboard.csv";
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{2,20}$");

    private final WordBankManager wordBankManager;
    private final LeaderboardManager leaderboardManager;

    public MainServer() {
        this.wordBankManager = new WordBankManager();
        this.leaderboardManager = new LeaderboardManager(LEADERBOARD_FILE);
    }

    public static void main(String[] args) throws IOException {
        MainServer app = new MainServer();
        app.start();
    }

    public void start() throws IOException {
        int port = DEFAULT_PORT;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.trim().isEmpty()) {
            try {
                port = Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
                port = DEFAULT_PORT;
            }
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/words", new WordsHandler());
        server.createContext("/api/check-username", new CheckUsernameHandler());
        server.createContext("/api/submit-score", new SubmitScoreHandler());
        server.createContext("/api/leaderboard", new LeaderboardHandler());
        server.createContext("/", new StaticFileHandler());

        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("====================================================");
        System.out.println("  TYPERACER // JAVA Server Running");
        System.out.println("  URL: http://localhost:" + port);
        System.out.println("  Leaderboard file: " + new File(LEADERBOARD_FILE).getAbsolutePath());
        System.out.println("====================================================");
    }

    // -------------------- API HANDLERS --------------------

    private class WordsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJsonError(exchange, 405, "Method Not Allowed");
                return;
            }
            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getRawQuery());
            WordBankManager.Difficulty difficulty = WordBankManager.Difficulty.fromString(params.get("difficulty"));
            int count = parseIntOrDefault(params.get("count"), 60);

            List<String> words = wordBankManager.getRandomWords(difficulty, count);
            StringBuilder json = new StringBuilder();
            json.append("{\"difficulty\":\"").append(difficulty.name()).append("\",\"words\":[");
            for (int i = 0; i < words.size(); i++) {
                if (i > 0) {
                    json.append(",");
                }
                json.append("\"").append(escapeJson(words.get(i))).append("\"");
            }
            json.append("]}");

            sendJson(exchange, 200, json.toString());
        }
    }

    private class CheckUsernameHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJsonError(exchange, 405, "Method Not Allowed");
                return;
            }
            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getRawQuery());
            String username = params.getOrDefault("username", "").trim();

            if (!USERNAME_PATTERN.matcher(username).matches()) {
                String response = String.format(
                        "{\"username\":\"%s\",\"valid\":false,\"exists\":false,\"message\":\"Username must be 2-20 characters (letters, numbers, _ or -).\"}",
                        escapeJson(username)
                );
                sendJson(exchange, 200, response);
                return;
            }

            ScoreEntry existing = leaderboardManager.findByUsername(username);
            if (existing != null) {
                String response = String.format(
                        "{\"username\":\"%s\",\"valid\":true,\"exists\":true,\"message\":\"Username is already on the leaderboard.\",\"existingBest\":%s}",
                        escapeJson(username), existing.toJson()
                );
                sendJson(exchange, 200, response);
            } else {
                String response = String.format(
                        "{\"username\":\"%s\",\"valid\":true,\"exists\":false,\"message\":\"Username is available.\"}",
                        escapeJson(username)
                );
                sendJson(exchange, 200, response);
            }
        }
    }

    private class SubmitScoreHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJsonError(exchange, 405, "Method Not Allowed");
                return;
            }
            String body = readRequestBody(exchange.getRequestBody());
            Map<String, String> payload = parseFlatJson(body);

            String username = payload.getOrDefault("username", "").trim();
            if (!USERNAME_PATTERN.matcher(username).matches()) {
                sendJsonError(exchange, 400, "Invalid username. Use 2-20 characters (letters, numbers, _ or -).");
                return;
            }

            String difficulty = WordBankManager.Difficulty.fromString(payload.get("difficulty")).name();
            int correctChars = parseIntOrDefault(payload.get("correctChars"), 0);
            int incorrectChars = parseIntOrDefault(payload.get("incorrectChars"), 0);
            int totalChars = parseIntOrDefault(payload.get("totalChars"), correctChars + incorrectChars);
            int durationSeconds = parseIntOrDefault(payload.get("durationSeconds"), 60);

            TypingMetricsCalculator.TypingMetrics metrics;
            try {
                metrics = TypingMetricsCalculator.calculate(correctChars, incorrectChars, totalChars, durationSeconds);
            } catch (IllegalArgumentException e) {
                sendJsonError(exchange, 400, e.getMessage());
                return;
            }

            ScoreEntry newEntry = new ScoreEntry(
                    username,
                    metrics.getNetWpm(),
                    metrics.getRawWpm(),
                    metrics.getAccuracy(),
                    difficulty,
                    System.currentTimeMillis()
            );

            LeaderboardManager.SubmissionResult result = leaderboardManager.submitScore(newEntry);

            String response = String.format(
                    "{\"wpm\":%.1f,\"rawWpm\":%.1f,\"accuracy\":%.1f,\"correctChars\":%d,\"incorrectChars\":%d,\"totalChars\":%d,\"difficulty\":\"%s\",\"rank\":%d,\"madeTopTen\":%b,\"personalBestUpdated\":%b,\"savedEntry\":%s}",
                    metrics.getNetWpm(),
                    metrics.getRawWpm(),
                    metrics.getAccuracy(),
                    metrics.getCorrectChars(),
                    metrics.getIncorrectChars(),
                    metrics.getTotalChars(),
                    escapeJson(difficulty),
                    result.getRank(),
                    result.isMadeTopTen(),
                    result.isPersonalBestUpdated(),
                    result.getSavedEntry().toJson()
            );

            sendJson(exchange, 200, response);
        }
    }

    private class LeaderboardHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJsonError(exchange, 405, "Method Not Allowed");
                return;
            }
            List<ScoreEntry> topScores = leaderboardManager.getTopScores();
            StringBuilder json = new StringBuilder();
            json.append("{\"entries\":[");
            for (int i = 0; i < topScores.size(); i++) {
                if (i > 0) {
                    json.append(",");
                }
                json.append(topScores.get(i).toJson());
            }
            json.append("]}");
            sendJson(exchange, 200, json.toString());
        }
    }

    // -------------------- STATIC FILE HANDLER --------------------

    private static class StaticFileHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendText(exchange, 405, "Method Not Allowed");
                return;
            }

            String requestPath = exchange.getRequestURI().getPath();
            if ("/".equals(requestPath) || requestPath.isEmpty()) {
                requestPath = "/index.html";
            }

            // Prevent directory traversal
            if (requestPath.contains("..")) {
                sendText(exchange, 403, "Forbidden");
                return;
            }

            File publicRoot = new File(PUBLIC_DIR).getCanonicalFile();
            File targetFile = new File(publicRoot, requestPath.substring(1)).getCanonicalFile();

            if (!targetFile.getPath().startsWith(publicRoot.getPath()) || !targetFile.exists() || targetFile.isDirectory()) {
                sendText(exchange, 404, "Not Found");
                return;
            }

            byte[] fileBytes = readFileBytes(targetFile);
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", getMimeType(targetFile.getName()));
            headers.set("Cache-Control", "no-cache");
            exchange.sendResponseHeaders(200, fileBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(fileBytes);
            }
        }

        private static byte[] readFileBytes(File file) throws IOException {
            try (InputStream is = new FileInputStream(file);
                 ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[4096];
                int read;
                while ((read = is.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
                return buffer.toByteArray();
            }
        }

        private static String getMimeType(String filename) {
            String lower = filename.toLowerCase();
            if (lower.endsWith(".html")) return "text/html; charset=UTF-8";
            if (lower.endsWith(".css")) return "text/css; charset=UTF-8";
            if (lower.endsWith(".js")) return "application/javascript; charset=UTF-8";
            if (lower.endsWith(".svg")) return "image/svg+xml";
            if (lower.endsWith(".json")) return "application/json; charset=UTF-8";
            return "application/octet-stream";
        }
    }

    // -------------------- UTILITIES --------------------

    private static void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=UTF-8");
        headers.set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendJsonError(HttpExchange exchange, int statusCode, String message) throws IOException {
        String json = "{\"error\":\"" + escapeJson(message) + "\"}";
        sendJson(exchange, statusCode, json);
    }

    private static void sendText(HttpExchange exchange, int statusCode, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String readRequestBody(InputStream is) throws IOException {
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[1024];
            int read;
            while ((read = is.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> parseQueryParams(String rawQuery) {
        Map<String, String> params = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return params;
        }
        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            int idx = pair.indexOf('=');
            try {
                if (idx > 0) {
                    String key = URLDecoder.decode(pair.substring(0, idx), "UTF-8");
                    String value = URLDecoder.decode(pair.substring(idx + 1), "UTF-8");
                    params.put(key, value);
                } else {
                    params.put(URLDecoder.decode(pair, "UTF-8"), "");
                }
            } catch (Exception ignored) {
            }
        }
        return params;
    }

    /**
     * Lightweight flat-JSON object parser (no external dependencies).
     */
    private static Map<String, String> parseFlatJson(String json) {
        Map<String, String> map = new HashMap<>();
        if (json == null) {
            return map;
        }
        Pattern pairPattern = Pattern.compile("\"([^\"]+)\"\\s*:\\s*(?:\"((?:\\\\.|[^\"\\\\])*)\"|(-?\\d+(?:\\.\\d+)?)|true|false|null)");
        Matcher matcher = pairPattern.matcher(json);
        while (matcher.find()) {
            String key = matcher.group(1);
            String strVal = matcher.group(2);
            String numVal = matcher.group(3);
            if (strVal != null) {
                map.put(key, strVal.replace("\\\"", "\"").replace("\\\\", "\\"));
            } else if (numVal != null) {
                map.put(key, numVal);
            }
        }
        return map;
    }

    private static int parseIntOrDefault(String val, int defaultVal) {
        if (val == null || val.trim().isEmpty()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    private static String escapeJson(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }
}
