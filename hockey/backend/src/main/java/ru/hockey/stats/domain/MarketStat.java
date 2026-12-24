package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "market_stat")
@Getter
@Setter
@NoArgsConstructor
public class MarketStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "calc_run_id", nullable = false)
    private CalcRun calcRun;

    @Column(name = "league_code", nullable = false, length = 20)
    private String leagueCode;

    /** Сезон среза статистики («2025/2026»); пустая строка — прогон до появления разбивки. */
    @Column(name = "season", nullable = false, length = 10)
    private String season = "";

    @Column(nullable = false, length = 20)
    private String method;

    @Column(nullable = false, length = 20)
    private String market;

    @Column(nullable = false, length = 10)
    private String side;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal line;

    @Column(name = "team_ref", length = 10)
    private String teamRef;

    @Column(nullable = false)
    private int wins;

    @Column(nullable = false)
    private int losses;

    @Column(nullable = false)
    private int pushes;

    /**
     * Сколько ставок рынка имели реальную котировку в odds_line. Проходимость
     * (wins/losses) считается по всем сыгранным матчам, а ROI — только по этим ставкам:
     * у лиг без линии иначе не было бы никакой статистики вовсе.
     */
    @Column(nullable = false)
    private int priced;

    /**
     * Максимальная серия проигранных подряд матчей по этой ставке на истории
     * (в пределах сезона). Возврат линии серию ни прерывает, ни продолжает.
     */
    @Column(name = "max_streak", nullable = false)
    private int maxStreak;

    /**
     * Текущая серия непопаданий: сколько ставок подряд по этому рынку не зашло на конец
     * истории. Это и есть «просадка» в подборе: 1 после первой ошибки, 2 после второй
     * подряд и так до победы, которая счётчик обнуляет.
     */
    @Column(name = "current_streak", nullable = false)
    private int currentStreak;

    /**
     * Средняя просадка: средняя длина завершённой серии непопаданий, то есть сумма
     * длин всех полос подряд идущих поражений, делённая на их число. {@link #maxStreak}
     * показывает пик, а эта величина — обычную глубину полосы неудач.
     */
    @Column(name = "avg_streak", nullable = false, precision = 6, scale = 2)
    private BigDecimal avgStreak = BigDecimal.ZERO;

    /**
     * Просадка на конец истории: насколько счёт (в единицах flat-ставки) ниже своего
     * максимума сейчас. 0 — ставка на пике или выше него.
     */
    @Column(name = "current_drawdown", nullable = false, precision = 8, scale = 3)
    private BigDecimal currentDrawdown = BigDecimal.ZERO;

    /**
     * Худшая просадка за историю — максимум падения счёта от достигнутого пика.
     * В отличие от {@link #maxStreak} учитывает коэффициенты: серия из десяти поражений
     * по 2.5 тяжелее серии из десяти поражений по 1.2.
     */
    @Column(name = "max_drawdown", nullable = false, precision = 8, scale = 3)
    private BigDecimal maxDrawdown = BigDecimal.ZERO;

    @Column(nullable = false, precision = 8, scale = 4)
    private BigDecimal roi = BigDecimal.ZERO;

    @Column(name = "avg_coef", precision = 6, scale = 3)
    private BigDecimal avgCoef;

    public int samples() {
        return wins + losses;
    }

    public double hitRate() {
        int total = samples();
        return total == 0 ? 0d : wins * 100d / total;
    }
}
