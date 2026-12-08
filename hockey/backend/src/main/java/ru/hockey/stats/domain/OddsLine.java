package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "odds_line")
@Getter
@Setter
@NoArgsConstructor
public class OddsLine {

    public static final String MARKET_TOTAL = "TOTAL";
    public static final String MARKET_TEAM_TOTAL = "TEAM_TOTAL";
    public static final String MARKET_HANDICAP = "HANDICAP";

    public static final String OVER = "OVER";
    public static final String UNDER = "UNDER";
    public static final String HOME = "HOME";
    public static final String AWAY = "AWAY";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "game_id", nullable = false)
    private Game game;

    @Column(nullable = false, length = 40)
    private String bookmaker = "MANUAL";

    @Column(nullable = false, length = 20)
    private String market;

    @Column(nullable = false, length = 10)
    private String side;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal line;

    @Column(nullable = false, precision = 6, scale = 3)
    private BigDecimal coef;

    @Column(name = "team_ref", length = 10)
    private String teamRef;

    @Column(name = "captured_at", nullable = false)
    private LocalDateTime capturedAt = LocalDateTime.now();

    public OddsLine(Game game, String bookmaker, String market, String side,
                    BigDecimal line, BigDecimal coef, String teamRef) {
        this.game = game;
        this.bookmaker = bookmaker;
        this.market = market;
        this.side = side;
        this.line = line;
        this.coef = coef;
        this.teamRef = teamRef;
    }
}
