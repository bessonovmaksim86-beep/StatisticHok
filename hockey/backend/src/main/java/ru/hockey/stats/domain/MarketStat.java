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
