import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Thread-safe manager for persistent Top 10 leaderboard storage using BufferedReader/BufferedWriter.
 * Enforces case-insensitive unique usernames.
 */
public class LeaderboardManager {

    private static final int MAX_LEADERBOARD_SIZE = 10;
    private static final String CSV_HEADER = "username,wpm,rawWpm,accuracy,difficulty,timestamp";

    private final File storageFile;
    private final List<ScoreEntry> entries;

    public static class SubmissionResult {
        private final ScoreEntry savedEntry;
        private final int rank;
        private final boolean madeTopTen;
        private final boolean personalBestUpdated;

        public SubmissionResult(ScoreEntry savedEntry, int rank, boolean madeTopTen, boolean personalBestUpdated) {
            this.savedEntry = savedEntry;
            this.rank = rank;
            this.madeTopTen = madeTopTen;
            this.personalBestUpdated = personalBestUpdated;
        }

        public ScoreEntry getSavedEntry() {
            return savedEntry;
        }

        public int getRank() {
            return rank;
        }

        public boolean isMadeTopTen() {
            return madeTopTen;
        }

        public boolean isPersonalBestUpdated() {
            return personalBestUpdated;
        }
    }

    public LeaderboardManager(String filePath) {
        this.storageFile = new File(filePath);
        this.entries = new ArrayList<>();
        loadFromFile();
    }

    /**
     * Loads existing leaderboard records from CSV using BufferedReader.
     */
    private synchronized void loadFromFile() {
        entries.clear();
        if (!storageFile.exists()) {
            return;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(storageFile), StandardCharsets.UTF_8))) {
            String line;
            boolean firstLine = true;
            while ((line = reader.readLine()) != null) {
                if (firstLine && line.trim().equalsIgnoreCase(CSV_HEADER)) {
                    firstLine = false;
                    continue;
                }
                firstLine = false;
                ScoreEntry entry = ScoreEntry.fromCsvLine(line);
                if (entry != null) {
                    entries.add(entry);
                }
            }
            Collections.sort(entries);
            trimToTopTen();
        } catch (IOException e) {
            System.err.println("Failed to read leaderboard file: " + e.getMessage());
        }
    }

    /**
     * Persists current Top 10 records to CSV using BufferedWriter.
     */
    private synchronized void saveToFile() {
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(storageFile, false), StandardCharsets.UTF_8))) {
            writer.write(CSV_HEADER);
            writer.newLine();
            for (ScoreEntry entry : entries) {
                writer.write(entry.toCsvLine());
                writer.newLine();
            }
            writer.flush();
        } catch (IOException e) {
            System.err.println("Failed to write leaderboard file: " + e.getMessage());
        }
    }

    private void trimToTopTen() {
        if (entries.size() > MAX_LEADERBOARD_SIZE) {
            entries.subList(MAX_LEADERBOARD_SIZE, entries.size()).clear();
        }
    }

    /**
     * Case-insensitive lookup for an existing player on the leaderboard.
     */
    public synchronized ScoreEntry findByUsername(String username) {
        if (username == null) {
            return null;
        }
        String target = username.trim();
        for (ScoreEntry entry : entries) {
            if (entry.getUsername().equalsIgnoreCase(target)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * Checks whether a username already exists on the leaderboard (case-insensitive).
     */
    public synchronized boolean isUsernameTaken(String username) {
        return findByUsername(username) != null;
    }

    /**
     * Returns an immutable copy of the current Top 10 leaderboard sorted by WPM then accuracy.
     */
    public synchronized List<ScoreEntry> getTopScores() {
        Collections.sort(entries);
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    /**
     * Submits a new score entry, enforcing unique usernames (updating if it beats the player's previous best)
     * and maintaining the Top 10 fastest records.
     */
    public synchronized SubmissionResult submitScore(ScoreEntry newEntry) {
        ScoreEntry existing = findByUsername(newEntry.getUsername());
        boolean personalBestUpdated = false;

        if (existing != null) {
            // Only replace if the new score ranks higher (compareTo < 0)
            if (newEntry.compareTo(existing) < 0) {
                entries.remove(existing);
                entries.add(newEntry);
                personalBestUpdated = true;
            }
        } else {
            entries.add(newEntry);
            personalBestUpdated = true;
        }

        Collections.sort(entries);
        trimToTopTen();
        saveToFile();

        ScoreEntry activeEntry = findByUsername(newEntry.getUsername());
        int rank = activeEntry != null ? entries.indexOf(activeEntry) + 1 : -1;
        boolean madeTopTen = rank >= 1 && rank <= MAX_LEADERBOARD_SIZE;

        return new SubmissionResult(
                activeEntry != null ? activeEntry : newEntry,
                rank,
                madeTopTen,
                personalBestUpdated
        );
    }
}
