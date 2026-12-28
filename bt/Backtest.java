import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** Одноразовый бэктест стратегий по SQL-дампу. */
public class Backtest {

    // индексы колонок
    static final int ID=0, DATE=1, C1=2, C2=3, P1H=4, P1G=5, P2H=6, P2G=7, P3H=8, P3G=9, P4H=10, P4G=11, LIGA=12;
    static final int TB4=13, TM8=14, TB25=15, TB3=16, TB35=17, TB45=18, TB5=19, TB55=20, TB6=21, TB65=22,
                     TB7=23, TB75=24, TB8=25, TB85=26, TB9=27, TM25=28, TM3=29, TM35=30, TM4=31, TM45=32,
                     TM5=33, TM55=34, TM6=35, TM65=36, TM7=37, TM75=38, TM85=39, TM9=40;
    static final int F155=41, F15=42, F145=43, F14=44, F135=45, F13=46, F125=47, F12=48, F115=49, F11=50,
                     F105=51, F10=52, F1_55=53, F1_5=54, F1_45=55, F1_4=56, F1_35=57, F1_3=58, F1_25=59,
                     F1_2=60, F1_15=61, F1_1=62, F1_05=63;
    static final int F255=64, F25=65, F245=66, F24=67, F235=68, F23=69, F225=70, F22=71, F215=72, F21=73,
                     F205=74, F20=75, F2_55=76, F2_5=77, F2_45=78, F2_4=79, F2_35=80, F2_3=81, F2_25=82,
                     F2_2=83, F2_15=84, F2_1=85, F2_05=86;

    record M(LocalDate date, String c1, String c2, int gh, int ga, String liga,
             Double tb55, Double tm55, Double f115, Double f215) {
        int total() { return gh + ga; }
    }

    static List<String> splitTuple(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQ = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\'') { inQ = !inQ; cur.append(ch); continue; }
            if (ch == ',' && !inQ) { out.add(cur.toString().trim()); cur.setLength(0); continue; }
            cur.append(ch);
        }
        out.add(cur.toString().trim());
        return out;
    }

    static Double num(String v) {
        if (v == null) return null;
        v = v.trim();
        if (v.isEmpty() || v.equalsIgnoreCase("NULL")) return null;
        try { double d = Double.parseDouble(v); return d == 0 ? null : d; } catch (Exception e) { return null; }
    }

    static String str(String v) {
        v = v.trim();
        if (v.length() >= 2 && v.startsWith("'") && v.endsWith("'")) return v.substring(1, v.length() - 1);
        return v;
    }

    public static void main(String[] args) throws Exception {
        String path = args.length > 0 ? args[0] : "Dump20260115/rune_new_table.sql";
        List<M> matches = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(path), StandardCharsets.UTF_8))) {
            String line;
            StringBuilder insert = new StringBuilder();
            while ((line = br.readLine()) != null) {
                if (line.startsWith("INSERT INTO")) {
                    insert.setLength(0);
                    insert.append(line);
                    // INSERT может занимать одну мега-строку
                    int vp = insert.indexOf("VALUES");
                    if (vp < 0) continue;
                    String body = insert.substring(vp + 6);
                    // разбить на кортежи верхнего уровня
                    int depth = 0; boolean inQ = false; int start = -1;
                    for (int i = 0; i < body.length(); i++) {
                        char ch = body.charAt(i);
                        if (ch == '\'') { inQ = !inQ; continue; }
                        if (inQ) continue;
                        if (ch == '(') { if (depth == 0) start = i + 1; depth++; }
                        else if (ch == ')') {
                            depth--;
                            if (depth == 0 && start >= 0) {
                                List<String> v = splitTuple(body.substring(start, i));
                                if (v.size() > LIGA) {
                                    try {
                                        int p4h = Integer.parseInt(v.get(P4H).trim());
                                        int p4g = Integer.parseInt(v.get(P4G).trim());
                                        int gh = Integer.parseInt(v.get(P1H).trim()) + Integer.parseInt(v.get(P2H).trim()) + Integer.parseInt(v.get(P3H).trim()) + Math.max(p4h, 0);
                                        int ga = Integer.parseInt(v.get(P1G).trim()) + Integer.parseInt(v.get(P2G).trim()) + Integer.parseInt(v.get(P3G).trim()) + Math.max(p4g, 0);
                                        matches.add(new M(LocalDate.parse(str(v.get(DATE))), str(v.get(C1)), str(v.get(C2)),
                                                gh, ga, str(v.get(LIGA)),
                                                num(v.get(TB55)), num(v.get(TM55)), num(v.get(F115)), num(v.get(F215))));
                                    } catch (Exception ignored) {}
                                }
                                start = -1;
                            }
                        }
                    }
                }
            }
        }

        System.out.println("Разобрано матчей: " + matches.size());
        Map<String, Integer> ligaCnt = new TreeMap<>();
        for (M m : matches) ligaCnt.merge(m.liga(), 1, Integer::sum);
        System.out.println("Лиги: " + ligaCnt);
        int with55 = 0;
        for (M m : matches) if (m.tb55() != null && m.tm55() != null) with55++;
        System.out.println("Матчей с кэфами на 5.5: " + with55);
        int withF = 0;
        for (M m : matches) if (m.f115() != null && m.f215() != null) withF++;
        System.out.println("Матчей с форами +1.5: " + withF);
        LocalDate minD = matches.stream().map(M::date).min(Comparator.naturalOrder()).orElse(null);
        LocalDate maxD = matches.stream().map(M::date).max(Comparator.naturalOrder()).orElse(null);
        System.out.println("Диапазон дат: " + minD + " .. " + maxD);

        // покрытие кэфами по лигам и сезонам
        Map<String, int[]> cover = new TreeMap<>();
        for (M m : matches) {
            int y = m.date().getYear();
            int sy = m.date().getMonthValue() >= 9 ? y : y - 1;
            String key = m.liga() + " " + sy + "/" + (sy + 1);
            int[] a = cover.computeIfAbsent(key, k -> new int[3]);
            a[0]++;
            if (m.tb55() != null && m.tm55() != null) a[1]++;
            if (m.f115() != null && m.f215() != null) a[2]++;
        }
        System.out.println("\nПокрытие кэфами (всего / тотал5.5 / форы+1.5):");
        for (Map.Entry<String, int[]> en : cover.entrySet()) {
            int[] a = en.getValue();
            if (a[1] > 0 || a[2] > 0)
                System.out.printf("  %-22s %5d / %5d / %5d%n", en.getKey(), a[0], a[1], a[2]);
        }

        for (String liga : ligaCnt.keySet()) {
            List<M> lm = new ArrayList<>();
            for (M m : matches) if (m.liga().equals(liga)) lm.add(m);
            lm.sort(Comparator.comparing(M::date));
            if (lm.isEmpty()) continue;
            System.out.println("\n================ " + liga + " (" + lm.size() + " матчей) ================");
            runAll(lm, liga);
        }
    }

    // ---------- движок стратегий ----------

    record Bet(LocalDate date, String team, String market, double koef, double stake, String res, double profit) {}

    static class Acc {
        int bets, win, lose, ret;
        double staked, profit, maxStake, peak, maxDD;
        int maxStep = 1;
        void add(Bet b) {
            bets++;
            staked += b.stake();
            profit += b.profit();
            maxStake = Math.max(maxStake, b.stake());
            if ("W".equals(b.res())) win++; else if ("L".equals(b.res())) lose++; else ret++;
            double eq = profit;
            peak = Math.max(peak, eq);
            maxDD = Math.min(maxDD, eq - peak);
        }
        double roi() { return staked > 0 ? profit * 100 / staked : 0; }
        String line() {
            return String.format("ставок=%d, В=%d, П=%d, возвр=%d, оборот=%.1f, прибыль=%+.1f, ROI=%+.1f%%, макс.ставка=%.1f, просадка=%.1f",
                    bets, win, lose, ret, staked, profit, roi(), maxStake, maxDD);
        }
    }

    static String outcome(M m, String team) {
        int gf, ga;
        if (m.c1().equals(team)) { gf = m.gh(); ga = m.ga(); }
        else if (m.c2().equals(team)) { gf = m.ga(); ga = m.gh(); }
        else return null;
        if (gf > ga) return "W";
        if (gf < ga) return "L";
        return "D";
    }

    static void runAll(List<M> matches, String liga) {
        // группируем матчи по команде в хронологическом порядке
        Map<String, List<M>> byTeam = new TreeMap<>();
        for (M m : matches) {
            byTeam.computeIfAbsent(m.c1(), k -> new ArrayList<>()).add(m);
            byTeam.computeIfAbsent(m.c2(), k -> new ArrayList<>()).add(m);
        }
        for (List<M> l : byTeam.values()) l.sort(Comparator.comparing(M::date));

        for (int season = 0; season < 2; season++) {
            LocalDate from, to;
            if (season == 0) { from = LocalDate.of(2024, 9, 1); to = LocalDate.of(2025, 7, 31); }
            else { from = LocalDate.of(2025, 9, 1); to = LocalDate.of(2026, 7, 31); }
            System.out.println("\n--- Сезон " + from.getYear() + "/" + (from.getYear() + 1) + " ---");
            mart(byTeam, from, to);
            gонка(byTeam, from, to);
            заслон(byTeam, from, to);
            качели(byTeam, from, to);
        }
    }

    // ===== Март: серия 3 подряд (В/П) -> ставка на продолжение, мартингейл =====
    // рынок-прокси: фора +1.5 на нужную сторону
    static void mart(Map<String, List<M>> byTeam, LocalDate from, LocalDate to) {
        Acc flat = new Acc(), mart = new Acc();
        for (Map.Entry<String, List<M>> e : byTeam.entrySet()) {
            String team = e.getKey();
            List<M> ms = e.getValue();
            String streak = null; int len = 0;
            String dir = null;            // зафиксированное направление серии на момент сигнала
            double stake = 1, lost = 0; int step = 1; boolean active = false;

            for (M m : ms) {
                boolean inSeason = !m.date().isBefore(from) && !m.date().isAfter(to);

                if (active && inSeason && dir != null) {
                    // ставим на продолжение зафиксированной серии через форy +1.5
                    boolean home = m.c1().equals(team);
                    Double koef; String market; boolean betOnHome;
                    if (dir.equals("W")) {
                        betOnHome = home;
                        market = home ? "Ф1(+1.5)" : "Ф2(+1.5)";
                        koef = home ? m.f115() : m.f215();
                    } else {
                        betOnHome = !home;
                        market = home ? "Ф2(+1.5)" : "Ф1(+1.5)";
                        koef = home ? m.f215() : m.f115();
                    }
                    if (koef != null) {
                        int diff = betOnHome ? (m.gh() - m.ga()) : (m.ga() - m.gh());
                        boolean won = diff + 1.5 > 0;
                        String res = won ? "W" : "L";
                        double p = won ? stake * (koef - 1) : -stake;
                        flat.add(new Bet(m.date(), team, market, koef, 1, res, won ? koef - 1 : -1));
                        mart.add(new Bet(m.date(), team, market, koef, stake, res, p));
                        if (won) { active = false; dir = null; stake = 1; lost = 0; step = 1; }
                        else { lost += stake; step++; stake = Math.ceil((lost + 1) / (koef - 1) * 100) / 100.0; }
                    }
                }

                String r = outcome(m, team);
                if (r == null || r.equals("D")) { streak = null; len = 0; }
                else if (r.equals(streak)) len++;
                else { streak = r; len = 1; }

                if (inSeason && !active && len >= 3) {
                    active = true; dir = streak; stake = 1; lost = 0; step = 1;
                }
            }
        }
        System.out.println("  Март        флэт : " + flat.line());
        System.out.println("  Март        март : " + mart.line());
    }

    // ===== Гонка: 2 из 3 последних матчей команды с тоталом >=6 -> ТБ(5.5) =====
    static void gонка(Map<String, List<M>> byTeam, LocalDate from, LocalDate to) {
        Acc flat = new Acc(), mart = new Acc();
        for (Map.Entry<String, List<M>> e : byTeam.entrySet()) {
            String team = e.getKey();
            List<M> ms = e.getValue();
            Deque<Boolean> hi = new ArrayDeque<>();
            double stake = 1, lost = 0; boolean active = false;

            for (M m : ms) {
                boolean inSeason = !m.date().isBefore(from) && !m.date().isAfter(to);
                if (inSeason && active) {
                    Double koef = m.tb55();
                    if (koef != null) {
                        boolean won = m.total() > 5.5;
                        String res = won ? "W" : "L";
                        double p = won ? stake * (koef - 1) : -stake;
                        flat.add(new Bet(m.date(), team, "ТБ(5.5)", koef, 1, res, won ? koef - 1 : -1));
                        mart.add(new Bet(m.date(), team, "ТБ(5.5)", koef, stake, res, p));
                        if (won) { active = false; stake = 1; lost = 0; }
                        else { lost += stake; stake = Math.ceil((lost + 1) / (koef - 1) * 100) / 100.0; }
                    }
                }
                hi.addLast(m.total() >= 6);
                if (hi.size() > 3) hi.removeFirst();
                int cnt = 0; for (boolean b : hi) if (b) cnt++;
                if (inSeason && !active && cnt >= 2 && hi.size() == 3) { active = true; stake = 1; lost = 0; }
            }
        }
        System.out.println("  Гонка       флэт : " + flat.line());
        System.out.println("  Гонка       март : " + mart.line());
    }

    // ===== Заслон: 3 последних матча команды с тоталом <=4 -> ТМ(5.5) =====
    static void заслон(Map<String, List<M>> byTeam, LocalDate from, LocalDate to) {
        Acc flat = new Acc(), mart = new Acc();
        for (Map.Entry<String, List<M>> e : byTeam.entrySet()) {
            String team = e.getKey();
            List<M> ms = e.getValue();
            Deque<Boolean> low = new ArrayDeque<>();
            double stake = 1, lost = 0; boolean active = false;

            for (M m : ms) {
                boolean inSeason = !m.date().isBefore(from) && !m.date().isAfter(to);
                if (inSeason && active) {
                    Double koef = m.tm55();
                    if (koef != null) {
                        boolean won = m.total() < 5.5;
                        String res = won ? "W" : "L";
                        double p = won ? stake * (koef - 1) : -stake;
                        flat.add(new Bet(m.date(), team, "ТМ(5.5)", koef, 1, res, won ? koef - 1 : -1));
                        mart.add(new Bet(m.date(), team, "ТМ(5.5)", koef, stake, res, p));
                        if (won) { active = false; stake = 1; lost = 0; }
                        else { lost += stake; stake = Math.ceil((lost + 1) / (koef - 1) * 100) / 100.0; }
                    }
                }
                low.addLast(m.total() <= 4);
                if (low.size() > 3) low.removeFirst();
                boolean all = low.size() == 3 && low.stream().allMatch(b -> b);
                if (inSeason && !active && all) { active = true; stake = 1; lost = 0; }
            }
        }
        System.out.println("  Заслон      флэт : " + flat.line());
        System.out.println("  Заслон      март : " + mart.line());
    }

    // ===== Качели: тотал >=7 -> ТМ(5.5); тотал <=3 -> ТБ(5.5) =====
    static void качели(Map<String, List<M>> byTeam, LocalDate from, LocalDate to) {
        Acc flat = new Acc(), mart = new Acc();
        for (Map.Entry<String, List<M>> e : byTeam.entrySet()) {
            String team = e.getKey();
            List<M> ms = e.getValue();
            String signal = null;
            String dir = null;
            double stake = 1, lost = 0; boolean active = false;

            for (M m : ms) {
                boolean inSeason = !m.date().isBefore(from) && !m.date().isAfter(to);
                if (inSeason && active && dir != null) {
                    boolean betUnder = dir.equals("U");
                    Double koef = betUnder ? m.tm55() : m.tb55();
                    if (koef != null) {
                        boolean won = betUnder ? m.total() < 5.5 : m.total() > 5.5;
                        String res = won ? "W" : "L";
                        double p = won ? stake * (koef - 1) : -stake;
                        flat.add(new Bet(m.date(), team, betUnder ? "ТМ(5.5)" : "ТБ(5.5)", koef, 1, res, won ? koef - 1 : -1));
                        mart.add(new Bet(m.date(), team, betUnder ? "ТМ(5.5)" : "ТБ(5.5)", koef, stake, res, p));
                        if (won) { active = false; dir = null; stake = 1; lost = 0; }
                        else { lost += stake; stake = Math.ceil((lost + 1) / (koef - 1) * 100) / 100.0; }
                    }
                }
                int t = m.total();
                if (t >= 7) signal = "U";
                else if (t <= 3) signal = "O";
                else signal = null;
                if (inSeason && !active && signal != null) { active = true; dir = signal; stake = 1; lost = 0; }
            }
        }
        System.out.println("  Качели      флэт : " + flat.line());
        System.out.println("  Качели      март : " + mart.line());
    }
}
