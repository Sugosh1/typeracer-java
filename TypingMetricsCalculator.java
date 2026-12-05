/**
 * Server-side validation and calculation helper for typing test metrics.
 */
public class TypingMetricsCalculator {

    private static final double CHARS_PER_WORD = 5.0;
    private static final int MAX_DURATION_SECONDS = 60;

    public static class TypingMetrics {
        private final double netWpm;
        private final double rawWpm;
        private final double accuracy;
        private final int correctChars;
        private final int incorrectChars;
        private final int totalChars;

        public TypingMetrics(double netWpm, double rawWpm, double accuracy,
                             int correctChars, int incorrectChars, int totalChars) {
            this.netWpm = roundOneDecimal(netWpm);
            this.rawWpm = roundOneDecimal(rawWpm);
            this.accuracy = roundOneDecimal(accuracy);
            this.correctChars = correctChars;
            this.incorrectChars = incorrectChars;
            this.totalChars = totalChars;
        }

        private static double roundOneDecimal(double val) {
            return Math.round(val * 10.0) / 10.0;
        }

        public double getNetWpm() {
            return netWpm;
        }

        public double getRawWpm() {
            return rawWpm;
        }

        public double getAccuracy() {
            return accuracy;
        }

        public int getCorrectChars() {
            return correctChars;
        }

        public int getIncorrectChars() {
            return incorrectChars;
        }

        public int getTotalChars() {
            return totalChars;
        }
    }

    /**
     * Validates character counts and duration, then computes Net WPM, Raw WPM, and Accuracy.
     *
     * @param correctChars    number of correctly typed characters
     * @param incorrectChars  number of mistyped characters
     * @param totalChars      total characters typed
     * @param durationSeconds test duration in seconds (1..60)
     * @return validated TypingMetrics
     */
    public static TypingMetrics calculate(int correctChars, int incorrectChars, int totalChars, int durationSeconds) {
        int safeCorrect = Math.max(0, correctChars);
        int safeIncorrect = Math.max(0, incorrectChars);
        int safeTotal = Math.max(safeCorrect + safeIncorrect, totalChars);

        // Sanity cap to prevent absurd client payloads (e.g. > 2000 chars in 60s = 400 WPM)
        if (safeTotal > 2500) {
            throw new IllegalArgumentException("Character count exceeds realistic typing limits.");
        }

        int safeDuration = Math.max(1, Math.min(durationSeconds, MAX_DURATION_SECONDS));
        double minutes = safeDuration / 60.0;

        double netWpm = (safeCorrect / CHARS_PER_WORD) / minutes;
        double rawWpm = (safeTotal / CHARS_PER_WORD) / minutes;
        double accuracy = safeTotal > 0 ? (safeCorrect * 100.0) / safeTotal : 0.0;
        accuracy = Math.max(0.0, Math.min(100.0, accuracy));

        return new TypingMetrics(netWpm, rawWpm, accuracy, safeCorrect, safeIncorrect, safeTotal);
    }
}
