import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Manages word pools categorized by difficulty (EASY, MEDIUM, HARD)
 * and serves randomized word sequences for typing tests.
 */
public class WordBankManager {

    public enum Difficulty {
        EASY, MEDIUM, HARD;

        public static Difficulty fromString(String value) {
            if (value == null) {
                return EASY;
            }
            switch (value.trim().toUpperCase()) {
                case "MEDIUM":
                    return MEDIUM;
                case "HARD":
                    return HARD;
                default:
                    return EASY;
            }
        }
    }

    private final Map<Difficulty, List<String>> wordPools;
    private final Random random;

    public WordBankManager() {
        this.wordPools = new EnumMap<>(Difficulty.class);
        this.random = new Random();
        initializePools();
    }

    private void initializePools() {
        wordPools.put(Difficulty.EASY, Arrays.asList(
                "time", "house", "water", "light", "world", "sound", "place", "stone", "flame", "river",
                "cloud", "green", "plant", "music", "dream", "table", "chair", "glass", "paper", "bread",
                "smile", "heart", "earth", "wind", "night", "star", "moon", "tree", "leaf", "road",
                "book", "page", "word", "line", "code", "byte", "disk", "port", "node", "loop",
                "fast", "slow", "high", "deep", "warm", "cool", "soft", "hard", "dark", "gold",
                "blue", "gray", "rain", "snow", "lake", "hill", "peak", "path", "door", "wall",
                "room", "home", "city", "town", "park", "bird", "fish", "wolf", "bear", "deer",
                "ship", "boat", "wing", "gear", "bolt", "wire", "lamp", "desk", "note", "card",
                "hand", "mind", "eyes", "step", "jump", "race", "goal", "team", "play", "work"
        ));

        wordPools.put(Difficulty.MEDIUM, Arrays.asList(
                "Rhythm", "Queue", "Subtle", "Pharaoh", "Ephemeral", "Labyrinth", "Ubiquitous", "Cacophony",
                "Quixotic", "Silhouette", "Algorithm", "Encapsulate", "Polymorphic", "Synchronize", "Architecture",
                "Phenomenon", "Conscience", "Bureaucracy", "Chameleon", "Dichotomy", "Equilibrium", "Fahrenheit",
                "Gargantuan", "Hierarchy", "Idiosyncrasy", "Juxtapose", "Kaleidoscope", "Luminescent", "Metamorphosis",
                "Nostalgia", "Obsidian", "Paradoxical", "Quintessential", "Resilience", "Serendipity", "Threshold",
                "Unanimous", "Vernacular", "Whimsical", "Xenophobia", "Zealous", "Ambiguous", "Benevolent",
                "Cryptic", "Diligent", "Eloquent", "Fastidious", "Gregarious", "Hypothesis", "Inevitable",
                "Jurisdiction", "Kinetic", "Lucid", "Meticulous", "Nebulous", "Ominous", "Pragmatic",
                "Reciprocal", "Scrutinize", "Tenacious", "Unorthodox", "Volatile", "Warranted", "Yielding",
                "Abstraction", "Inheritance", "Interface", "Comparator", "Persistence", "Validation", "Throughput",
                "Concurrency", "Determinism", "Recursion", "Heuristic", "Catalyst", "Spectrum", "Velocity"
        ));

        wordPools.put(Difficulty.HARD, Arrays.asList(
                "Java@2026!", "3.14159%", "{index: #4}", "\"syntax_error\"", "ArrayList<T>", "O(n*log(n))",
                "http://8080", "try{catch}", "std::vector", "0xFF_A9", "Map<K,V>", "lambda->x*2",
                "printf(\"%d\");", "regex^[a-z]+$", "SHA-256:9f8c", "port=8080;", "user_id#42", "diff>=0.05",
                "while(true){}", "sum+=val[i];", "/*comment*/", "null!=ptr?", "a&&b||!c", "100%_valid",
                "$HOME/.env", "git:main~1", "v2.4.1-rc3", "CPU@4.8GHz", "C:\\Windows\\", "UTF-8;q=0.9",
                "fn(x)=>x^2", "key=\"value\"", "arr[0..9]", "err!=nil;", "#define_MAX", "chmod+x_755",
                "SELECT*FROM", "JOIN_ON(id)", "50/50=1.0", "temp=-40.5C", "uuid:4a7f-9b", "async/await",
                "stream().map()", "Collectors::toList", "HttpServer#80", "BufferedReader!", "Comparable<T>",
                "Math.pow(2,10)", "System.out::println", "throw_new_IOException()"
        ));
    }

    /**
     * Returns a randomized list of words for the requested difficulty.
     * Avoids placing the exact same word back-to-back.
     */
    public List<String> getRandomWords(Difficulty difficulty, int count) {
        int safeCount = Math.max(1, Math.min(count, 200));
        List<String> pool = wordPools.getOrDefault(difficulty, wordPools.get(Difficulty.EASY));
        List<String> result = new ArrayList<>(safeCount);

        String previous = null;
        while (result.size() < safeCount) {
            List<String> shuffled = new ArrayList<>(pool);
            Collections.shuffle(shuffled, random);
            for (String word : shuffled) {
                if (result.size() >= safeCount) {
                    break;
                }
                if (word.equals(previous) && pool.size() > 1) {
                    continue;
                }
                result.add(word);
                previous = word;
            }
        }
        return result;
    }
}
