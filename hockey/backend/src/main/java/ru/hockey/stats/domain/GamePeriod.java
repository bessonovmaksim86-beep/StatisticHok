package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "game_period")
@Getter
@Setter
@NoArgsConstructor
public class GamePeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "game_id", nullable = false)
    private Game game;

    @Column(name = "period_no", nullable = false)
    private int periodNo;

    @Column(name = "home_goals", nullable = false)
    private int homeGoals;

    @Column(name = "away_goals", nullable = false)
    private int awayGoals;

    public GamePeriod(Game game, int periodNo, int homeGoals, int awayGoals) {
        this.game = game;
        this.periodNo = periodNo;
        this.homeGoals = homeGoals;
        this.awayGoals = awayGoals;
    }
}
