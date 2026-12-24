package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "prediction")
@Getter
@Setter
@NoArgsConstructor
public class Prediction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "calc_run_id", nullable = false)
    private CalcRun calcRun;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "game_id", nullable = false)
    private Game game;

    @Column(nullable = false, length = 20)
    private String method;

    @Column(nullable = false, length = 20)
    private String market;

    @Column(nullable = false, length = 10)
    private String side;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal line;

    @Column(precision = 6, scale = 3)
    private BigDecimal expected;

    @Column(name = "hit_rate", precision = 6, scale = 2)
    private BigDecimal hitRate;

    @Column(precision = 8, scale = 4)
    private BigDecimal roi;

    @Column(nullable = false)
    private int samples;

    /** Максимальная серия проигранных подряд матчей по этому рынку метода — та же просадка, что в статистике. */
    @Column(name = "max_streak", nullable = false)
    private int maxStreak = 0;

    @Column(length = 300)
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
