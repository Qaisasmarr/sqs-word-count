package jobs;

public class WordCountChecks {
    private static void check(String name, String text, int words, int chars) {
        int actualWords = WordCount.count(text);
        int actualChars = WordCount.characters(text);
        assert actualWords == words : name + ": expected " + words + " words, got " + actualWords;
        assert actualChars == chars : name + ": expected " + chars + " characters, got " + actualChars;
        assert WordCount.hasWord(text) == (words > 0) : name + ": hasWord disagrees with count";
    }

    public static void main(String[] args) {
        check("empty", "", 0, 0);
        check("only whitespace", " \t\r\n\u00a0\u2003", 0, 6);
        check("nonbreaking spaces", "\u00a0hello\u00a0world", 2, 12);
        check("Unicode spaces", "one\u2003two", 2, 7);
        check("simple sentence", "one two three", 3, 13);
        check("punctuation and line breaks", "hello,\tworld!\n", 2, 14);
        check("supplementary code point", "hi \ud83d\ude00", 2, 4);

        // Characters are code points, not UTF-16 units or visual clusters.
        check("combining accent", "e\u0301", 1, 2);
        check("joined emoji", "\ud83d\udc69\u200d\ud83d\udcbb", 1, 3);
        check("Chinese without spaces", "\u4f60\u597d\u4e16\u754c", 1, 4);
        check("Chinese with spaces", "\u4f60\u597d \u4e16\u754c", 2, 5);

        // Both inputs occupy 64 KiB when encoded as UTF-8.
        check("many short words", "a ".repeat(32768), 32768, 65536);
        check("one long multibyte word", "\u00e9".repeat(32768), 1, 32768);
        System.out.println("Word count checks passed");
    }
}
