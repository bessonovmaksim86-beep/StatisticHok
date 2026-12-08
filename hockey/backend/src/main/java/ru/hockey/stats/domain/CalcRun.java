package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "calc_run")
@Getter
@Setter
@NoArgsConstructor
public class CalcRun {

    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "league_code", nullable = false, length = 20)
    private String leagueCode;

    @Column(nullable = false, length = 20)
    private String method;

    @Column(name = "window_size", nullable = false)
    private int windowSize;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt = LocalDateTime.now();

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "games_total", nullable = false)
    private int gamesTotal;

    @Column(nullable = false, length = 12)
    private String status = RUNNING;

    @Column(length = 500)
    private String message;
}
