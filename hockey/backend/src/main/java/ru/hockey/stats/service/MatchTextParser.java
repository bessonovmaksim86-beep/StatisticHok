package ru.hockey.stats.service;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Разбор текста, скопированного со sports-сайта.
 *
 * В исходном проекте это делали newSetMatches1() и newSetKof(): они читали строки по
 * жёстким смещениям (strarr[i+7], strarr[i+9] и т.д.) и молча падали на IndexOutOfBounds,
 * если в буфере обмена оказывалась лишняя пустая строка. Здесь разбор идёт по шаблонам,
 * а любая неясность возвращается пользователю списком предупреждений, а не исключением.
 *
 * Поддерживаются два формата.
 *
 * 1) Табличный (основной, одна строка на матч):
 *      05.10.2025 Ак Барс - Авангард 3:1 (1:0, 1:1, 1:0)
 *      2025-10-05 | Ак Барс | Авангард | 1:0 1:1 1:0
 *
 * 2) Построчный дамп как в старом приложении:
 *      2025
 *      05.10 19:00
 *      Ак Барс
 *      -
 *      Авангард
 *      1
 *      0
 *      1
 *      1
 *      1
 *      0
 */
@Service
public class MatchTextParser {

    /**
     * Формат A: «05.10.2025 Ак Барс - Авангард 3:1 (1:0, 1:1, 1:0)».
     * Между счётом и периодами таблицы вставляют пометку исхода: «ОТ», «OT», «2ОТ», «Б», «SO».
     * Без её учёта такая строка не разбиралась и терялась молча.
     */
    private static final Pattern LINE_DASH = Pattern.compile(
            "^\\s*(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\.\\d{1,2}(?:\\.\\d{2,4})?)"
                    + "\\s+(.+?)\\s+[-–—]\\s+(.+?)\\s+(\\d+)\\s*[:]\\s*(\\d+)\\s*"
                    + "(?:\\d?\\s*(?:ОТ|OT|Б|SO|GWS|бул\\.?))?\\s*"
                    + "(?:\\(([^)]*)\\))?\\s*$");

    /** Формат B: «2025-10-05 | Ак Барс | Авангард | 1:0 1:1 1:0». */
    private static final Pattern LINE_PIPE = Pattern.compile(
            "^\\s*(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\.\\d{1,2}(?:\\.\\d{2,4})?)"
                    + "\\s*\\|\\s*([^|]+?)\\s*\\|\\s*([^|]+?)\\s*\\|\\s*(.+?)\\s*$");

    private static final Pattern DATE_ONLY = Pattern.compile("^\\s*(\\d{1,2}\\.\\d{1,2}(\\.\\d{2,4})?)\\b.*$");

    private static final Pattern PERIOD_PAIRS = Pattern.compile("(\\d+)\\s*[:.-]\\s*(\\d+)");

    public record ParseOutcome(List<ParsedMatch> matches, List<String> errors) {
        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    public ParseOutcome parse(String text) {
        if (text == null || text.isBlank()) {
            return new ParseOutcome(List.of(), List.of("Пустой текст"));
        }
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");

        List<ParsedMatch> table = parseTable(lines);
        if (!table.isEmpty()) {
            // Табличный режим молча пропускает всё, что не подошло под шаблоны.
            // О строках, похожих на матч (есть дата), но не разобранных, предупреждаем —
            // иначе из 40 вставленных строк незаметно импортом берутся 35.
            List<String> warnings = new ArrayList<>();
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                if (line.isBlank()) {
                    continue;
                }
                boolean looksLikeMatch = DATE_ONLY.matcher(line).matches();
                boolean parsed = LINE_DASH.matcher(line).matches() || LINE_PIPE.matcher(line).matches();
                if (looksLikeMatch && !parsed) {
                    warnings.add("строка " + (i + 1) + " не разобрана: " + clean(line));
                }
            }
            return new ParseOutcome(table, warnings);
        }
        return parseBlock(lines);
    }

    private List<ParsedMatch> parseTable(String[] lines) {
        List<ParsedMatch> result = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            Matcher pipe = LINE_PIPE.matcher(line);
            if (pipe.matches()) {
                addMatch(result, pipe.group(1), pipe.group(2), pipe.group(3), pipe.group(4));
                continue;
            }
            Matcher dash = LINE_DASH.matcher(line);
            if (dash.matches()) {
                String score = dash.group(4) + ":" + dash.group(5);
                addMatch(result, dash.group(1), dash.group(2), dash.group(3),
                        score + (dash.group(6) == null ? "" : " (" + dash.group(6) + ")"));
            }
        }
        return result;
    }

    /** Собирает матч из разобранной строки: «3:1 (1:0, 1:1, 1:0)» → счёт и периоды. */
    private void addMatch(List<ParsedMatch> target, String rawDate, String rawHome,
                          String rawAway, String rawScore) {
        LocalDate date = resolveDate(rawDate);
        String home = clean(rawHome);
        String away = clean(rawAway);
        if (date == null || home.isEmpty() || away.isEmpty() || home.equals(away)) {
            return;
        }

        // Сначала периоды из скобок, затем — все пары «гол:гол» вне скобок как общий счёт.
        String periodsPart = "";
        int open = rawScore.indexOf('(');
        int close = rawScore.lastIndexOf(')');
        String outside = rawScore;
        if (open >= 0 && close > open) {
            periodsPart = rawScore.substring(open + 1, close);
            outside = rawScore.substring(0, open);
        }

        List<int[]> periods = parsePeriods(periodsPart.isEmpty() ? null : periodsPart);
        Matcher total = PERIOD_PAIRS.matcher(outside);
        Integer homeScore = null;
        Integer awayScore = null;
        if (total.find()) {
            homeScore = Integer.parseInt(total.group(1));
            awayScore = Integer.parseInt(total.group(2));
        } else if (!periods.isEmpty()) {
            homeScore = periods.stream().mapToInt(p -> p[0]).sum();
            awayScore = periods.stream().mapToInt(p -> p[1]).sum();
        }
        if (homeScore == null) {
            return;
        }
        // Если пар несколько и первая — это общий счёт, периоды берём из скобок;
        // если скобок нет, а пар ровно три/четыре — считаем их периодами.
        if (periods.isEmpty()) {
            Matcher all = PERIOD_PAIRS.matcher(outside);
            List<int[]> pairs = new ArrayList<>();
            while (all.find() && pairs.size() < 5) {
                pairs.add(new int[]{Integer.parseInt(all.group(1)), Integer.parseInt(all.group(2))});
            }
            if (pairs.size() >= 3) {
                periods = pairs;
                homeScore = pairs.stream().mapToInt(p -> p[0]).sum();
                awayScore = pairs.stream().mapToInt(p -> p[1]).sum();
            }
        }

        target.add(new ParsedMatch(date.toString(), home, away, homeScore, awayScore, periods, List.of()));
    }

    private ParseOutcome parseBlock(String[] lines) {
        List<ParsedMatch> result = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int seasonYear = guessSeasonYear(lines);

        for (int i = 0; i < lines.length; i++) {
            Matcher dm = DATE_ONLY.matcher(lines[i]);
            if (!dm.matches()) {
                continue;
            }
            LocalDate date = resolveDate(dm.group(1), seasonYear);
            if (date == null) {
                continue;
            }
            List<String> block = new ArrayList<>();
            for (int j = i + 1; j < lines.length && block.size() < 12; j++) {
                String s = lines[j].trim();
                if (s.isEmpty() || s.equals("После") || s.equals("ОТ") || s.matches("^\\d{1,2}:\\d{2}$")) {
                    continue;
                }
                if (DATE_ONLY.matcher(s).matches()) {
                    break;
                }
                block.add(s);
            }
            // Нужно как минимум: 2 названия + 6 чисел периодов (или 2 числа общего счёта).
            List<String> teams = new ArrayList<>();
            List<Integer> numbers = new ArrayList<>();
            for (String s : block) {
                if (s.matches("^-+$")) {
                    continue;
                }
                if (s.matches("^-?\\d+$")) {
                    numbers.add(Integer.parseInt(s));
                } else if (teams.size() < 2 && !s.matches("^[A-Za-zА-Яа-я .]{1,3}$")) {
                    teams.add(clean(s));
                }
            }
            if (teams.size() < 2) {
                errors.add("Строка " + (i + 1) + " (" + date + "): не нашёл названия команд");
                continue;
            }
            List<int[]> periods = new ArrayList<>();
            Integer home = null;
            Integer away = null;
            if (numbers.size() >= 6) {
                for (int p = 0; p + 1 < 6; p += 2) {
                    periods.add(new int[]{numbers.get(p), numbers.get(p + 1)});
                }
                home = periods.stream().mapToInt(p -> p[0]).sum();
                away = periods.stream().mapToInt(p -> p[1]).sum();
            } else if (numbers.size() >= 2) {
                home = numbers.get(0);
                away = numbers.get(1);
            } else {
                errors.add("Строка " + (i + 1) + " (" + date + "): нет счёта");
                continue;
            }
            result.add(new ParsedMatch(date.toString(), teams.get(0), teams.get(1), home, away, periods, List.of()));
        }
        return new ParseOutcome(result, errors);
    }

    private List<int[]> parsePeriods(String raw) {
        List<int[]> periods = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return periods;
        }
        Matcher m = PERIOD_PAIRS.matcher(raw);
        while (m.find() && periods.size() < 5) {
            periods.add(new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))});
        }
        return periods;
    }

    /** Хоккейный сезон идёт через Новый год: даты до августа относим к следующему году. */
    private LocalDate resolveDate(String raw) {
        return resolveDate(raw, LocalDate.now().getYear());
    }

    private LocalDate resolveDate(String raw, int fallbackYear) {
        try {
            String s = raw.trim();
            if (s.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                return LocalDate.parse(s);
            }
            String[] parts = s.split("\\.");
            int day = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            int year = parts.length > 2
                    ? (parts[2].length() == 2 ? 2000 + Integer.parseInt(parts[2]) : Integer.parseInt(parts[2]))
                    : (month < 8 ? fallbackYear + 1 : fallbackYear);
            return LocalDate.of(year, month, day);
        } catch (Exception e) {
            return null;
        }
    }

    private int guessSeasonYear(String[] lines) {
        for (String line : lines) {
            String t = line.trim();
            if (t.matches("^\\d{4}$")) {
                return Integer.parseInt(t);
            }
        }
        return LocalDate.now().getYear();
    }

    private String clean(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }
}
