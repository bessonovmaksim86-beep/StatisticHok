package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "game")
@Getter
@Setter
@NoArgsConstructor
public class Game {

    public static final String SCHEDULED = "SCHEDULED";
    public static final String LIVE = "LIVE";
    public static final String FINAL = "FINAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "league_id", nullable = false)
    private League league;

    @Column(name = "season", nullable = false, length = 10)
    private String season;

    @Column(name = "play_date", nullable = false)
    private LocalDate playDate;

    @Column(name = "kickoff_at")
    private LocalDateTime kickoffAt;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "home_team_id", nullable = false)
    private Team homeTeam;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "away_team_id", nullable = false)
    private Team awayTeam;

    @Column(name = "home_score")
    private Integer homeScore;

    @Column(name = "away_score")
    private Integer awayScore;

    @Column(nullable = false, length = 12)
    private String status = SCHEDULED;

    @Column(name = "period_type", length = 8)
    private String periodType;

    @Column(nullable = false, length = 20)
    private String source = "MANUAL";

    /** Код турнира из источника: NHL — 2 регулярка, 3 плей-офф, 1 предсезонка, 9 олимпиада. */
    @Column(name = "game_type")
    private Integer gameType;

    @Column(name = "external_id", length = 40)
    private String externalId;

    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("periodNo ASC")
    private List<GamePeriod> periods = new ArrayList<>();

    public void addPeriod(int periodNo, int homeGoals, int awayGoals) {
        periods.removeIf(p -> p.getPeriodNo() == periodNo);
        periods.add(new GamePeriod(this, periodNo, homeGoals, awayGoals));
    }

    public boolean isFinal() {
        return FINAL.equals(status);
    }

    public int totalHome() {
        return homeScore == null ? 0 : homeScore;
    }

    public int totalAway() {
        return awayScore == null ? 0 : awayScore;
    }
}
