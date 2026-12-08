package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "team")
@Getter
@Setter
@NoArgsConstructor
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "league_id", nullable = false)
    private League league;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "short_name", length = 10)
    private String shortName;

    @Column(name = "external_id", length = 40)
    private String externalId;

    public Team(League league, String name, String shortName, String externalId) {
        this.league = league;
        this.name = name;
        this.shortName = shortName;
        this.externalId = externalId;
    }
}
