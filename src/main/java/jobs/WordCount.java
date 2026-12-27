package jobs;

import java.util.regex.Pattern;

public class WordCount {
    private static final Pattern WORD = Pattern.compile("\\S+", Pattern.UNICODE_CHARACTER_CLASS);

    static boolean hasWord(String input) {
        return WORD.matcher(input).find();
    }

    public static int count(String input) {
        var matcher = WORD.matcher(input);
        int words = 0;
        while (matcher.find()) {
            words++;
        }
        return words;
    }
}
