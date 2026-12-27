package de.cayu.cms.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rules of the code that the compiler does not check. Reads the sources (Gradle runs the tests in services/core).
 */
class ArchitectureTest {

    private static final Path SOURCES = Path.of("src/main/java");

    private static List<Path> javaFiles() {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(file -> file.toString().endsWith(".java")).sorted().toList();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static String read(final Path file) {
        try {
            return Files.readString(file);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Test
    void readsTheSources() {
        assertThat(javaFiles()).hasSizeGreaterThan(100);
    }

    /**
     * Sessions and transactions only by annotation on a named method ({@code @WithSession}, {@code @WithTransaction}) —
     * never opened inside the code with {@code Panache.withSession(...)}: where the database work happens stays visible,
     * and resources never touch the database themselves. A step that must work without a session in between (files,
     * passkey check, mail) gets its own annotated method.
     */
    @Test
    void noSessionOpenedInsideTheCode() {
        final List<String> found = javaFiles().stream()
                .filter(file -> read(file).contains("Panache.with"))
                .map(Path::toString)
                .toList();
        assertThat(found).as("Panache.withSession/withTransaction instead of an annotated method").isEmpty();
    }

    /**
     * The date of today comes only from SiteClock.today() — in the time zone of the website (its country). LocalDate.now() alone takes the zone of the server
     * (UTC in Docker): a post published at 0:30 in Berlin got the date of the day before. Moments ({@code Instant.now()}) are fine, they have no day.
     */
    @Test
    void todayIsTheDayOfTheWebsite() {
        final List<String> found = javaFiles().stream()
                .filter(file -> !file.endsWith("publish/control/SiteClock.java"))
                // a calendar asked for now: "LocalDate.now()" ✓, "LocalDateTime.now(zone)" ✓, "Instant.now()" ✗ (a moment, no day)
                .filter(file -> java.util.regex.Pattern.compile("\\b(LocalDate|LocalDateTime|LocalTime|ZonedDateTime|OffsetDateTime|Year)\\.now\\(")
                        .matcher(read(file)).find())
                .map(Path::toString)
                .toList();
        assertThat(found).as("the current date or time of a calendar — use SiteClock.today()").isEmpty();
    }

    /**
     * Letters are changed with {@code Locale.ROOT}: without a locale Java takes the language of the server, and a Turkish one makes "ı" of "I" — "MAIL" would be
     * "maıl", an address or code no longer found.
     */
    @Test
    void lettersAreChangedWithoutTheLanguageOfTheServer() {
        final List<String> found = javaFiles().stream()
                .filter(file -> read(file).contains("toLowerCase()") || read(file).contains("toUpperCase()"))
                .map(Path::toString)
                .toList();
        assertThat(found).as("toLowerCase()/toUpperCase() without Locale.ROOT").isEmpty();
    }

    /** Going back to a Vert.x context after work on a worker thread happens in one place (Workers) — with the reason, not copied. */
    @Test
    void workerHopsGoThroughWorkers() {
        final List<String> found = javaFiles().stream()
                .filter(file -> !file.endsWith("common/Workers.java"))
                .filter(file -> read(file).contains("runOnContext"))
                .map(Path::toString)
                .toList();
        assertThat(found).as("back to a Vert.x context by hand — use Workers.blocking/then").isEmpty();
    }

    /** Resources (boundary) go through services — never straight to a repository. */
    @Test
    void resourcesUseServicesNotRepositories() {
        final List<String> found = javaFiles().stream()
                .filter(file -> file.getFileName().toString().endsWith("Resource.java"))
                .filter(file -> read(file).contains("Repository"))
                .map(Path::toString)
                .toList();
        assertThat(found).as("resources using a repository").isEmpty();
    }

    /**
     * A list of a repository has an order, or a comment says why any will do ({@code // any order: …}): without one the database answers as it likes, and the same
     * content gave another sitemap.xml from run to run. Services call {@code listAll()} only for what is counted, looked up or sorted afterwards.
     */
    @Test
    void everyListHasAnOrderOrAReason() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            if (file.getFileName().toString().endsWith("Repository.java")) {
                final List<String> lines = read(file).lines().toList();
                for (int i = 0; i < lines.size(); i++) {
                    if (LISTED.matcher(lines.get(i)).find() && !orderKnown(lines, i)) {
                        found.add(SOURCES.relativize(file) + ":" + (i + 1));
                    }
                }
            }
        }
        assertThat(found).as("a list without order by — or \"// any order: …\" with the reason").isEmpty();
    }

    /** A whole list asked for: {@code this.find("name = ?1", name).list()} ✓, {@code this.listAll()} ✓, {@code this.find("id = ?1", id).firstResult()} ✗. */
    private static final java.util.regex.Pattern LISTED = java.util.regex.Pattern.compile("\\.list\\(\\)|this\\.list(All)?\\(");
    /** The order in the query, in its constant or variable, or the reason: {@code order by name} ✓, {@code OF_PAGE_NEWEST_FIRST} ✓, {@code + order,} ✓, {@code OF_USER} ✗. */
    private static final java.util.regex.Pattern ORDER = java.util.regex.Pattern.compile("order by|_FIRST\\b|\\+ order\\b|// any order: ");

    /** In the line of the query or the one before it (a long query, or the comment). */
    private static boolean orderKnown(final List<String> lines, final int index) {
        return ORDER.matcher(lines.get(index)).find() || index > 0 && ORDER.matcher(lines.get(index - 1)).find();
    }

    /**
     * A method fits on a screen: at most {@link #MAX_METHOD_LINES} lines, split where a part has a name of its own. The longer ones of today are in the list with their
     * length: they may only become shorter.
     */
    @Test
    void methodsStayShort() {
        final Map<String, Integer> tooLong = new HashMap<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                final java.util.regex.Matcher start = METHOD_START.matcher(lines.get(i));
                if (start.find()) {
                    final int length = lines.subList(i, lines.size()).indexOf("    }") + 1;
                    // the name of the method, the only part in brackets
                    final int name = 1;
                    final String method = file.getFileName() + " " + start.group(name);
                    if (length > MAX_METHOD_LINES) {
                        tooLong.merge(method, length, Math::max);
                    }
                }
            }
        }
        final List<String> found = tooLong.entrySet().stream()
                .filter(entry -> entry.getValue() > LONGER_FOR_NOW.getOrDefault(entry.getKey(), MAX_METHOD_LINES))
                .map(entry -> entry.getKey() + ": " + entry.getValue() + " lines")
                .sorted()
                .toList();
        assertThat(found).as("methods longer than " + MAX_METHOD_LINES + " lines (or longer than they were)").isEmpty();
        assertThat(tooLong.keySet()).as("short enough now: remove from LONGER_FOR_NOW").containsAll(LONGER_FOR_NOW.keySet());
    }

    /** Most lines of a method with its head and closing bracket — about one screen; the rule of this project, not of a standard. */
    private static final int MAX_METHOD_LINES = 60;
    /** The longer methods when the rule came, with their length. */
    private static final Map<String, Integer> LONGER_FOR_NOW = Map.of("ImportPlan.java keptSettings", 62, "ImportPlan.java pages", 62, "SiteLayout.java layoutInstance", 61);
    /** The head of a method of a class: {@code     public Uni<Void> save(final Page page) {} ✓, {@code     private static final int MAX = count();} ✗, {@code         if (on) {} ✗. */
    private static final java.util.regex.Pattern METHOD_START = java.util.regex.Pattern.compile("^ {4}(?! )(?!return |new )[^=;(@]* ([a-z]\\w*)\\([^;]*$");

    /**
     * Regular expressions are hard to read: every Pattern constant has a comment right above it (what it lets through,
     * an example that passes and one that does not), every one written straight into the code
     * ({@code replaceAll("…")}, {@code regexp = "…"} …) a comment in the three lines before. Only a plain list of choices
     * ({@code "^(calm|vivid)$"}) explains itself.
     */
    @Test
    void everyRegularExpressionIsExplained() {
        final List<String> unexplained = new java.util.ArrayList<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                final String line = lines.get(i);
                if (line.contains("Pattern.compile(")) {
                    // the declaration may start on the line before ("… Pattern NAME =" ⏎ "Pattern.compile(…)")
                    final int declaration = line.contains("static final Pattern") || i == 0 ? i : i - 1;
                    if (!isCommentEnd(lines, declaration - 1)) {
                        unexplained.add(file.getFileName() + ":" + (i + 1));
                    }
                } else if (INLINE_REGEX.matcher(line).find() && !line.contains(".matcher(") && !CHOICES.matcher(line).find()
                        && !commentBefore(lines, i)) {
                    // ".matcher(…).replaceAll("…")" uses a named Pattern, the string is only what replaces
                    unexplained.add(file.getFileName() + ":" + (i + 1));
                }
            }
        }
        assertThat(unexplained).as("regular expressions without a comment").isEmpty();
    }

    /**
     * A text that comes twice in a class is a named constant — one place to change it, and the name says what it is. Not counted: constants themselves, enum tables,
     * annotations, log and exception messages, and texts without a letter ({@code ""}, {@code ", "}, {@code "/"}). Names that mean the same in several classes stay in one
     * shared class (BlockJson, FormJson, SiteJson, TemplateJson, TemplateData).
     */
    @Test
    void repeatedTextsAreConstants() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            final Map<String, Integer> counts = new HashMap<>();
            for (final String statement : statements(read(file))) {
                final boolean skipped = statement.contains("static final") || statement.contains("Log.") || statement.contains("Exception(");
                if (skipped) {
                    continue;
                }
                final java.util.regex.Matcher literal = LITERAL.matcher(statement);
                while (literal.find()) {
                    final String text = literal.group(1);
                    final String letters = ESCAPE.matcher(text).replaceAll("");
                    if (text.length() > 1 && LETTER.matcher(letters).find()) {
                        counts.merge(text, 1, Integer::sum);
                    }
                }
            }
            counts.forEach((text, count) -> {
                if (count > 1) {
                    found.add(SOURCES.relativize(file) + ": \"" + text + "\" " + count + "x");
                }
            });
        }
        assertThat(found).as("the same text more than once in a class — make it a constant").isEmpty();
    }

    /**
     * The code without comments, text blocks and char literals, cut into statements at ";", "{" and "}" outside of strings. The constants of an enum (everything from
     * "enum X {" to the first ";") count as one declaration and are left out.
     */
    private static List<String> statements(final String source) {
        final List<String> result = new ArrayList<>();
        final StringBuilder statement = new StringBuilder();
        boolean enumConstants = false;
        int i = 0;
        while (i < source.length()) {
            final char c = source.charAt(i);
            if (source.startsWith("\"\"\"", i)) {
                i = source.indexOf("\"\"\"", i + 3) + 3;
            } else if (source.startsWith("/*", i)) {
                i = source.indexOf("*/", i + 2) + 2;
            } else if (source.startsWith("//", i)) {
                final int end = source.indexOf('\n', i);
                i = end < 0 ? source.length() : end;
            } else if (c == '@' && i + 1 < source.length() && Character.isJavaIdentifierStart(source.charAt(i + 1))) {
                i = endOfAnnotation(source, i);
            } else if (c == '\'' || c == '"') {
                final int end = endOfLiteral(source, i);
                // strings are kept for counting, chars are left out (a '"' would start a string)
                statement.append(c == '"' ? source.substring(i, end) : " ");
                i = end;
            } else if (c == ';' || c == '{' || c == '}') {
                if (!enumConstants) {
                    result.add(statement.toString());
                }
                enumConstants = !enumConstants && c == '{' && ENUM_START.matcher(statement).find();
                statement.setLength(0);
                i++;
            } else {
                statement.append(c);
                i++;
            }
        }
        result.add(statement.toString());
        return result;
    }

    /** Where the annotation starting at {@code start} ends: after its name and, if it has values, after their closing bracket ({@code @Produces({"a", "b"})}). */
    private static int endOfAnnotation(final String source, final int start) {
        int i = start + 1;
        while (i < source.length() && (Character.isJavaIdentifierPart(source.charAt(i)) || source.charAt(i) == '.')) {
            i++;
        }
        int next = i;
        while (next < source.length() && Character.isWhitespace(source.charAt(next))) {
            next++;
        }
        if (next >= source.length() || source.charAt(next) != '(') {
            return i;
        }
        int depth = 0;
        i = next;
        do {
            final char c = source.charAt(i);
            if (c == '"' || c == '\'') {
                i = endOfLiteral(source, i);
                continue;
            }
            depth += c == '(' ? 1 : c == ')' ? -1 : 0;
            i++;
        } while (depth > 0 && i < source.length());
        return i;
    }

    /** Where the string or char literal starting at {@code start} ends (after its closing quote; a quote after a backslash does not close it). */
    private static int endOfLiteral(final String source, final int start) {
        final char quote = source.charAt(start);
        int i = start + 1;
        while (i < source.length() && source.charAt(i) != quote) {
            i += source.charAt(i) == '\\' ? 2 : 1;
        }
        return i + 1;
    }

    /** A string literal (group 1: its text, escapes kept): "a\\"b" ✓ as one. */
    private static final java.util.regex.Pattern LITERAL = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    /** An escape in a string: "\\n", "\\"". */
    private static final java.util.regex.Pattern ESCAPE = java.util.regex.Pattern.compile("\\\\.");
    /** A letter, any language. */
    private static final java.util.regex.Pattern LETTER = java.util.regex.Pattern.compile("\\p{L}");
    /** The start of an enum: its constants follow. */
    private static final java.util.regex.Pattern ENUM_START = java.util.regex.Pattern.compile("\\benum\\s+\\w+");

    /**
     * A caught exception is not swallowed in silence: the catch logs it, throws on, or says in a comment why neither is needed ("not a date: the answer is invalid").
     */
    @Test
    void everyCaughtExceptionIsLoggedOrExplained() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains("catch (") && !handled(lines, i)) {
                    found.add(SOURCES.relativize(file) + ":" + (i + 1));
                }
            }
        }
        assertThat(found).as("catch without a log, a throw or a comment why").isEmpty();
    }

    /**
     * A failure in a {@code Uni} chain is not swallowed in silence either: replaced by a value only by its kind ({@code onFailure(NotFoundException.class)}), else it
     * is logged, handed on or explained in a comment. A database that fails for a moment would otherwise look like "is not there".
     */
    @Test
    void everyFailureOfAChainIsNamedLoggedOrExplained() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                if (RECOVERED_FROM_ANYTHING.matcher(lines.get(i)).find() && !recoveryHandled(lines, i)) {
                    found.add(SOURCES.relativize(file) + ":" + (i + 1));
                }
            }
        }
        assertThat(found).as("onFailure().recoverWith… without a kind, a log or a comment why").isEmpty();
    }

    /**
     * A ternary ({@code a ? b : c}) only with one plain condition — nested or with {@code &&}/{@code ||} it becomes if/else or a switch, it reads badly
     * otherwise. {@code x == null ? "" : x} ✓, {@code a ? b : c ? d : e} ✗, {@code a != null && a.ok() ? a : null} ✗.
     */
    @Test
    void ternariesStayPlain() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().map(ArchitectureTest::codeOnly).toList();
            for (int i = 0; i < lines.size(); i++) {
                String statement = lines.get(i);
                if (statement.strip().startsWith("? ") && i > 0) {
                    // the condition stands on the line before: "final String x = a && b" ⏎ "? c : d"
                    statement = lines.get(i - 1) + " " + statement;
                }
                if (!statement.contains("?")) {
                    continue;
                }
                final boolean nested = count(statement, '?') > 1;
                if (nested || CONDITION_JOINED.matcher(conditionOf(statement)).find()) {
                    found.add(SOURCES.relativize(file) + ":" + (i + 1));
                }
            }
        }
        assertThat(found).as("ternary nested or with && / || — write if/else or a switch").isEmpty();
    }

    /**
     * A part of a regular expression is read by its name, never by its number: {@code final int address = 2;} with a comment what it holds, then
     * {@code link.group(address)}. {@code matcher.group(address)} ✓, {@code matcher.group(2)} ✗.
     */
    @Test
    void regexGroupsAreNamed() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                if (NUMBERED_GROUP.matcher(lines.get(i)).find()) {
                    found.add(SOURCES.relativize(file) + ":" + (i + 1));
                }
            }
        }
        assertThat(found).as("group(number) — give the part a name").isEmpty();
    }

    /** A group read by its number: {@code .group(2)} ✓, {@code .group(address)} ✗, {@code .groupCount()} ✗. */
    private static final java.util.regex.Pattern NUMBERED_GROUP = java.util.regex.Pattern.compile("\\.group\\(\\d+\\)");

    /**
     * A step of a Uni chain gets what it does as a lambda or a method reference, never as a call: {@code .call(this.audit(id))} runs audit at once,
     * while the chain is put together — before the steps above it have happened. {@code .call(() -> this.audit(id))} ✓,
     * {@code .call(this::audit)} ✓, {@code .replaceWith(items)} ✓ (a value, nothing runs), {@code .call(this.audit(id))} ✗.
     */
    @Test
    void chainStepsWaitForTheirTurn() {
        final List<String> found = new ArrayList<>();
        for (final Path file : javaFiles()) {
            final String source = read(file);
            final java.util.regex.Matcher step = CHAIN_STEP.matcher(source);
            while (step.find()) {
                final String argument = argumentAt(source, step.end());
                if (runsAtOnce(argument)) {
                    final long line = source.substring(0, step.start()).lines().count();
                    found.add(SOURCES.relativize(file) + ":" + line + " " + step.group() + argument + ")");
                }
            }
        }
        assertThat(found).as("a chain step called at once — give it a lambda: () -> …, x -> … or this::…").isEmpty();
    }

    /** The argument of the step, up to its closing bracket — texts and characters skipped, they may hold brackets ("(", ')'). */
    private static String argumentAt(final String source, final int start) {
        int depth = 1;
        int index = start;
        while (index < source.length() && depth > 0) {
            final char character = source.charAt(index);
            if (character == '"' || character == '\'') {
                index = endOfQuoted(source, index);
            } else if (character == '(') {
                depth++;
            } else if (character == ')') {
                depth--;
            }
            index++;
        }
        return source.substring(start, index - 1).strip();
    }

    /** Where a text or a character that starts at {@code start} ends — a quote after a backslash does not end it. */
    private static int endOfQuoted(final String source, final int start) {
        final char quote = source.charAt(start);
        int index = start + 1;
        while (index < source.length() && source.charAt(index) != quote) {
            if (source.charAt(index) == '\\') {
                index++;
            }
            index++;
        }
        return index;
    }

    /** A call in the argument, outside of a lambda or a method reference: it would run while the chain is put together. */
    private static boolean runsAtOnce(final String argument) {
        final int bracket = argument.indexOf('(');
        if (bracket < 0) {
            // a value or a variable: nothing runs
            return false;
        }
        final String head = argument.substring(0, bracket);
        if (head.contains("::")) {
            return false;
        }
        // "x -> …", "_ -> …", "() -> …" or "(a, b) -> …"
        return !LAMBDA_START.matcher(argument).find();
    }

    /** A step of a Uni chain that takes what it does: {@code .call(} ✓, {@code .flatMap(} ✓, {@code .replaceWith(} ✓, {@code .map(} ✗ (pure, may be anything). */
    private static final java.util.regex.Pattern CHAIN_STEP = java.util.regex.Pattern.compile("\\.(call|flatMap|chain|replaceWith|invoke|transformToUni|transformToUniAndConcatenate)\\(");
    /** The start of a lambda: {@code page -> } ✓, {@code _ -> } ✓, {@code () -> } ✓, {@code (a, b) -> } ✓, {@code this.audit(} ✗. */
    private static final java.util.regex.Pattern LAMBDA_START = java.util.regex.Pattern.compile("^(\\w+|\\([\\w\\s,]*\\))\\s*->");

    /** Texts, characters, comments and the wildcard of generics left out — they may hold a "?" that is no ternary. */
    private static String codeOnly(final String line) {
        if (line.strip().startsWith("*") || line.strip().startsWith("/*")) {
            return "";
        }
        final String noTexts = TEXT_OR_CHARACTER.matcher(line).replaceAll("\"\"");
        final int comment = noTexts.indexOf("//");
        final String noComment = comment < 0 ? noTexts : noTexts.substring(0, comment);
        return WILDCARD.matcher(noComment).replaceAll("<");
    }

    /**
     * The condition of the first ternary: back from the "?" to where it starts on its own bracket level — an open "(", ",", ";", "{" or an
     * assignment "=" (not "==", "!=", "<=", ">=").
     */
    private static String conditionOf(final String statement) {
        final int question = statement.indexOf('?');
        int depth = 0;
        for (int i = question - 1; i >= 0; i--) {
            final char character = statement.charAt(i);
            if (character == ')') {
                depth++;
            } else if (character == '(' && depth > 0) {
                depth--;
            } else if (depth == 0 && (character == '(' || character == ',' || character == ';' || character == '{' || isAssignment(statement, i))) {
                return statement.substring(i + 1, question);
            }
        }
        return statement.substring(0, question);
    }

    /** "=" alone: {@code x = a} ✓, {@code a == b} ✗, {@code a != b} ✗, {@code a >= b} ✗. */
    private static boolean isAssignment(final String statement, final int index) {
        if (statement.charAt(index) != '=') {
            return false;
        }
        final char before = index > 0 ? statement.charAt(index - 1) : ' ';
        final char after = index + 1 < statement.length() ? statement.charAt(index + 1) : ' ';
        return "=!<>".indexOf(before) < 0 && after != '=';
    }

    /** A text or a character in the code: {@code "a \"b\""} ✓, {@code '?'} ✓, {@code name} ✗. */
    private static final java.util.regex.Pattern TEXT_OR_CHARACTER = java.util.regex.Pattern.compile("\"(\\\\.|[^\"\\\\])*\"|'(\\\\.|[^'\\\\])'");
    /** The wildcard of a generic type: {@code List<?>} ✓, {@code <? extends T>} ✓, {@code a ? b : c} ✗. */
    private static final java.util.regex.Pattern WILDCARD = java.util.regex.Pattern.compile("<\\s*\\?");
    /** Two conditions joined: {@code a && b} ✓, {@code a || b} ✓, {@code a & b} ✗. */
    private static final java.util.regex.Pattern CONDITION_JOINED = java.util.regex.Pattern.compile("&&|\\|\\|");

    /** The block of the catch in line {@code start} (up to its closing bracket) logs, throws or has a comment. */
    private static boolean handled(final List<String> lines, final int start) {
        int depth = 1;
        for (int i = start + 1; i < lines.size() && depth > 0; i++) {
            final String line = lines.get(i);
            depth += count(line, '{') - count(line, '}');
            if (line.contains("Log.") || line.contains("throw ") || line.strip().startsWith("//")) {
                return true;
            }
        }
        return false;
    }

    /** Every failure replaced: {@code .onFailure().recoverWithNull()} ✓, {@code .onFailure(NotFoundException.class).recoverWithNull()} ✗. */
    private static final java.util.regex.Pattern RECOVERED_FROM_ANYTHING = java.util.regex.Pattern.compile("\\.onFailure\\(\\)\\.recoverWith");
    /** The failure logged, explained, or given to a method that deals with it: {@code this::failed} ✓, {@code reason(failure)} ✓, {@code _ -> null} ✗. */
    private static final java.util.regex.Pattern FAILURE_USED = java.util.regex.Pattern.compile("Log\\.|^\\s*//|this::|\\b(failure|error)\\)");

    /** The recovery in line {@code start} (up to its closing bracket), or the line before it ({@code .onFailure().invoke(… Log …)}), deals with the failure. */
    private static boolean recoveryHandled(final List<String> lines, final int start) {
        if (start > 0 && FAILURE_USED.matcher(lines.get(start - 1)).find()) {
            return true;
        }
        int depth = 0;
        for (int i = start; i < lines.size(); i++) {
            // the first line may close a step before: "}).onFailure().recoverWithItem(failure -> {" opens one block
            final String line = i == start ? lines.get(i).substring(lines.get(i).indexOf(".onFailure()")) : lines.get(i);
            if (FAILURE_USED.matcher(line).find()) {
                return true;
            }
            depth += count(line, '{') - count(line, '}');
            if (depth <= 0) {
                return false;
            }
        }
        return false;
    }

    private static int count(final String line, final char character) {
        return (int) line.chars().filter(c -> c == character).count();
    }

    /** A regular expression as a string in the code: {@code .replaceAll("}, {@code .matches("}, {@code .split("}, {@code regexp = "}. */
    private static final java.util.regex.Pattern INLINE_REGEX =
            java.util.regex.Pattern.compile("\\.(replaceAll|replaceFirst|matches|split)\\(\"|regexp = \"");
    /** A plain list of choices: {@code regexp = "^(a|b|c)$"} — letters and "|" only. */
    private static final java.util.regex.Pattern CHOICES = java.util.regex.Pattern.compile("regexp = \"\\^?\\(?[a-z|]+\\)?\\$?\"");

    private static boolean isCommentEnd(final List<String> lines, final int index) {
        if (index < 0) {
            return false;
        }
        final String line = lines.get(index).strip();
        return line.endsWith("*/") || line.startsWith("//");
    }

    private static boolean commentBefore(final List<String> lines, final int index) {
        if (lines.get(index).contains("//")) {
            return true;
        }
        for (int before = index - 1; before >= Math.max(0, index - 3); before--) {
            if (isCommentEnd(lines, before)) {
                return true;
            }
        }
        return false;
    }
}
