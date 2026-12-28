import ru.hockey.stats.calc.ScorePicks;
import ru.hockey.stats.calc.SimpleGame;
import ru.hockey.stats.calc.TeamForm;
import ru.hockey.stats.calc.TeamFormCalculator;
import ru.hockey.stats.calc.TotalPredictor;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/**
 * Диагностика: какой перевес по исходам даёт каждый метод на реальных матчах NHL.
 */
public class Diag {

    record G(LocalDate date, long id, long homeId, long awayId, String home, String away, int hg, int ag) {}

    public static void main(String[] args) throws Exception {
        String url = "jdbc:mysql://127.0.0.1:3306/hockey_stats?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        List<G> games = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(url, "root", "12345");
             Statement st = c.createStatement()) {
            ResultSet rs = st.executeQuery(
                "SELECT g.play_date,g.id,g.home_team_id,g.away_team_id,ht.name,at.name,g.home_score,g.away_score "
              + "FROM game g JOIN league l ON l.id=g.league_id "
              + "JOIN team ht ON ht.id=g.home_team_id JOIN team at ON at.id=g.away_team_id "
              + "WHERE l.code='NHL' AND g.status='FINAL' ORDER BY g.play_date,g.id");
            while (rs.next()) {
                games.add(new G(rs.getDate(1).toLocalDate(), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                        rs.getString(5), rs.getString(6), rs.getInt(7), rs.getInt(8)));
            }
        }
        System.out.println("Матчей NHL: " + games.size());

        List<SimpleGame> simple = new ArrayList<>();
        for (G g : games) {
            simple.add(new SimpleGame(g.date(), g.id(), g.homeId(), g.awayId(), g.home(), g.away(), g.hg(), g.ag()));
        }
        TeamFormCalculator calc = new TeamFormCalculator(simple);
        double avg = calc.leagueAverageGoals(LocalDate.MAX);
        System.out.printf("Средний тотал лиги: %.2f%n", avg);

        Map<String, int[]> byMethod = new TreeMap<>();
        Map<String, double[]> sums = new TreeMap<>();
        for (String m : TotalPredictor.METHODS) {
            byMethod.put(m, new int[4]);
            sums.put(m, new double[2]);
        }
        int[] fact = new int[3];

        for (G g : games) {
            SimpleGame probe = new SimpleGame(g.date(), g.id(), g.homeId(), g.awayId(), g.home(), g.away(), 0, 0);
            for (String m : TotalPredictor.METHODS) {
                TotalPredictor.Prediction p = TotalPredictor.predict(m, calc, probe, avg);
                int[] cell = byMethod.get(m);
                if (p.isEmpty()) { cell[3]++; continue; }
                int ph = ScorePicks.goals(p.homeTotal());
                int pa = ScorePicks.goals(p.awayTotal());
                sums.get(m)[0] += p.homeTotal();
                sums.get(m)[1] += p.awayTotal();
                if (ph > pa) cell[0]++; else if (ph == pa) cell[1]++; else cell[2]++;
            }
            if (g.hg() > g.ag()) fact[0]++; else if (g.hg() == g.ag()) fact[1]++; else fact[2]++;
        }

        System.out.printf("%nФакт: П1=%d  Х=%d  П2=%d%n", fact[0], fact[1], fact[2]);
        System.out.printf("%n%-10s %7s %6s %7s %6s %9s %9s%n",
                "метод", "прог.П1", "прог.Х", "прог.П2", "пусто", "ср home", "ср away");
        for (String m : TotalPredictor.METHODS) {
            int[] c = byMethod.get(m);
            int n = c[0] + c[1] + c[2];
            double[] s = sums.get(m);
            System.out.printf("%-10s %7d %6d %7d %6d %9.2f %9.2f%n", m, c[0], c[1], c[2], c[3],
                    n == 0 ? 0 : s[0] / n, n == 0 ? 0 : s[1] / n);
        }

        // Проверка формы: сколько матчей нужной площадки попадает в окна.
        System.out.println("\n--- форма последней команды-гостя (окно 1 и 10) ---");
        G last = games.get(games.size() - 1);
        for (int w : new int[]{1, 5, 10}) {
            TeamForm h = calc.form(last.homeId(), last.date(), w);
            TeamForm a = calc.form(last.awayId(), last.date(), w);
            System.out.printf("окно %2d: хозяин %s%n", w, h);
            System.out.printf("окно %2d: гость  %s%n", w, a);
        }
    }
}
