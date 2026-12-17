package com.zkerhub.link.app;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Source-text pins for the tests that cannot run Android code (HudTests, ScreenCheckTests). A pin reads the class with its comments
 * stripped, takes one method whole (braces balanced), takes all white space out and compares it with the expected text, taken
 * out the same way. A commented-out line, a dead guard, a second call that undoes the first, a local that shadows a field or one
 * more call all change the text, so they fail the pin; a substring check lets them pass.
 */
final class SourcePins {
    private final Path src;

    SourcePins(Path probeDir) {
        src = probeDir.resolve("src/com/zkerhub/link/app");
    }

    /** The class without its comments; string and character literals are left as they are. */
    String bare(String cls) throws Exception {
        String s = new String(Files.readAllBytes(src.resolve(cls + ".java")), java.nio.charset.StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (s.charAt(j) != c) {
                    j += s.charAt(j) == '\\' ? 2 : 1;
                }
                out.append(s, i, j + 1);
                i = j + 1;
            } else if (s.startsWith("//", i)) {
                while (i < s.length() && s.charAt(i) != '\n') {
                    i++;
                }
            } else if (s.startsWith("/*", i)) {
                i = s.indexOf("*/", i) + 2;
                out.append(' ');
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /** The class with comments and all white space taken out, for counting calls. */
    String flat(String cls) throws Exception {
        return squash(bare(cls));
    }

    static String squash(String s) {
        return s.replaceAll("\\s+", "");
    }

    /** The body of the one member that starts with {@code head}, braces included and white space taken out. */
    String body(String cls, String head, int declared) throws Exception {
        String s = bare(cls);
        int at = s.indexOf(head);
        fail(at < 0, cls + ": no " + head);
        fail(s.indexOf(head, at + 1) >= 0, cls + ": " + head + " is there twice");
        // The name is declared {declared} times in all: an overload with other parameters is one more and fails the pin
        String name = head.substring(0, head.indexOf('(')).trim();
        name = name.substring(name.lastIndexOf(' ') + 1);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?<![\\w.])(?!(?:return|new|else|throw|case)\\s)[\\w<>\\[\\].]+\\s+" + java.util.regex.Pattern.quote(name)
                        + "\\s*\\(\\s*(?:\\)|[\\w<>\\[\\].]+\\s+\\w+\\s*[,)])")
                .matcher(s);
        int found = 0;
        while (m.find()) {
            found++;
        }
        fail(found != declared, cls + ": " + name + " is declared " + found + " times, not " + declared + " (an overload)");
        int open = s.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                i++;
                while (s.charAt(i) != c) {
                    i += s.charAt(i) == '\\' ? 2 : 1;
                }
                continue;
            }
            depth += c == '{' ? 1 : c == '}' ? -1 : 0;
            if (depth == 0) {
                return squash(s.substring(open, i + 1));
            }
        }
        throw new AssertionError(cls + ": " + head + " never closes");
    }

    /** The body of {@code head} must be exactly {@code expected}, white space aside. */
    void same(String cls, String head, String expected) throws Exception {
        same(cls, head, 1, expected);
    }

    /** As above for a name declared {@code declared} times in the class (a known overload); only the one at {@code head} is compared. */
    void same(String cls, String head, int declared, String expected) throws Exception {
        String body = body(cls, head, declared);
        fail(!body.equals(squash(expected)), cls + ": " + head + " is not what is pinned, it is " + body);
    }

    static int count(String s, String part) {
        return s.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    /** {@code part} (white space taken out) must appear {@code times} times in the whole class. */
    void times(String cls, String part, int times) throws Exception {
        int n = count(flat(cls), squash(part));
        fail(n != times, cls + ": " + part + " is there " + n + " times, not " + times);
    }

    /** {@code part} (white space taken out) must appear {@code times} times in all the app source together. */
    void timesAll(String part, int times) throws Exception {
        int n = 0;
        try (java.util.stream.Stream<Path> files = Files.list(src)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String name = f.getFileName().toString();
                n += count(flat(name.substring(0, name.length() - 5)), squash(part));
            }
        }
        fail(n != times, "app source: " + part + " is there " + n + " times, not " + times);
    }

    private static void fail(boolean bad, String message) {
        if (bad) {
            throw new AssertionError(message);
        }
    }
}
