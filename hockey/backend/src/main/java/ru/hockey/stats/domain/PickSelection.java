package ru.hockey.stats.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Отметка «в подбор» из таблицы рынков метода (вкладка «Статистика»).
 *
 * <p>Одна строка = конкретный чемпионат + метод + рынок + сторона + линия + команда,
 * то есть ровно та ставка, которую показывает строка статистики. Отмеченные строки
 * образуют список источников, по которому собираются подбор ставок и прогнозы:
 * не отмеченные в подбор и прогнозы не попадают, а сравнение методов ограничивается
 * отмеченными.
 *
 * <p>Если у чемпионата отметок нет вовсе, фильтра нет: работают все источники.
 * Иначе пустая вкладка «Подбор» означала бы «ничего не найдено» до первой отметки.
 */
@Entity
@Table(name = "pick_selection")
@Getter
@Setter
@NoArgsConstructor
public class PickSelection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "league_code", nullable = false, length = 20)
    private String leagueCode;

    @Column(nullable = false, length = 20)
    private String method;

    @Column(nullable = false, length = 20)
    private String market;

    @Column(nullable = false, length = 10)
    private String side;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal line;

    /** HOME/AWAY для рынков одной команды; null — рынок матча (тотал, исход, обе забьют). */
    @Column(name = "team_ref", length = 10)
    private String teamRef;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}