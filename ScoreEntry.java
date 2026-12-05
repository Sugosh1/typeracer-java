import java.util.Objects;

/**
 * Represents a single typing test score entry for the leaderboard.
 * Implements Comparable to sort primarily by highest WPM, then by highest accuracy.
 */
public class ScoreEntry implements Comparable<ScoreEntry> {

    private final String username;
    private final double wpm;
    private final double rawWpm;
    private final double accuracy;
    private final String difficulty;
    private final long timestamp;

    public ScoreEntry(String username, double wpm, double rawWpm, double accuracy, String difficulty, long timestamp) {
        this.username = Objects.requireNonNull(username, "Username cannot be null").trim();
        this.wpm = roundOneDecimal(wpm);
        this.rawWpm = roundOneDecimal(rawWpm);
        this.accuracy = roundOneDecimal(accuracy);
        this.difficulty = normalizeDifficulty(difficulty);
        this.timestamp = timestamp;
    }

    private static double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String normalizeDifficulty(String diff) {
        if (diff == null) {
            return "EASY";
        }
        String upper = diff.trim().toUpperCase();
        if ("MEDIUM".equals(upper) || "HARD".equals(upper)) {
            return upper;
        }
        return "EASY";
    }

    public String getUsername() {
        return username;
    }

    public double getWpm() {
        return wpm;
    }

    public double getRawWpm() {
        return rawWpm;
    }

    public double getAccuracy() {
        return accuracy;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public long getTimestamp() {
        return timestamp;
    }

    /**
     * Sorts descending by WPM, then descending by accuracy, then ascending by timestamp.
     */
    @Override
    public int compareTo(ScoreEntry other) {
        int wpmCompare = Double.compare(other.wpm, this.wpm);
        if (wpmCompare != 0) {
            return wpmCompare;
        }
        int accCompare = Double.compare(other.accuracy, this.accuracy);
        if (accCompare != 0) {
            return accCompare;
        }
        return Long.compare(this.timestamp, other.timestamp);
    }

    /**
     * Serializes the entry to a CSV-safe line.
     */
    public String toCsvLine() {
        String safeUser = username.replace(",", "_").replace("\n", "").replace("\r", "");
        return String.format("%s,%.1f,%.1f,%.1f,%s,%d",
                safeUser, wpm, rawWpm, accuracy, difficulty, timestamp);
    }

    /**
     * Parses a ScoreEntry from a CSV line. Returns null if malformed.
     */
    public static ScoreEntry fromCsvLine(String line) {
        if (line == null || line.trim().isEmpty()) {
            return null;
        }
        String[] parts = line.split(",");
        if (parts.length < 6) {
            return null;
        }
        try {
            String user = parts[0].trim();
            double wpm = Double.parseDouble(parts[1].trim());
            double rawWpm = Double.parseDouble(parts[2].trim());
            double accuracy = Double.parseDouble(parts[3].trim());
            String difficulty = parts[4].trim();
            long timestamp = Long.parseLong(parts[5].trim());
            if (user.isEmpty()) {
                return null;
            }
            return new ScoreEntry(user, wpm, rawWpm, accuracy, difficulty, timestamp);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Serializes the entry to a JSON object string.
     */
    public String toJson() {
        return String.format(
                "{\"username\":\"%s\",\"wpm\":%.1f,\"rawWpm\":%.1f,\"accuracy\":%.1f,\"difficulty\":\"%s\",\"timestamp\":%d}",
                escapeJson(username), wpm, rawWpm, accuracy, escapeJson(difficulty), timestamp
        );
    }

    private static String escapeJson(String input) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}
