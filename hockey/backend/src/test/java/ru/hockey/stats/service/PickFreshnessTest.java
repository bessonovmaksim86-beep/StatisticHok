package ru.hockey.stats.service;

import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.Game;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * В подбор ставок идут только матчи, которые ещё можно сыграть. Вчерашняя вечерняя
 * игра со статусом SCHEDULED (её не успели закрыть фид) к полуночи уже состоитесь,
 * и ставка на неё бессмысленна.
 */
class PickFreshnessTest {

    private static Game game(LocalDateTime kickoff, LocalDate playDate) {
        Game g = new Game();
        g.setKickoffAt(kickoff);
        g.setPlayDate(playDate);
        return g;
    }

    @Test
    void gameStartedHoursAgoIsExcluded() {
        LocalDateTime kickoff = LocalDateTime.now(ZoneOffset.UTC).minusHours(4);
        assertFalse(PickService.notStartedTooLongAgo(game(kickoff, kickoff.toLocalDate())),
                "матч начался 4 часа назад — ставка на него уже не делается");
    }

    @Test
    void gameStartingSoonIsIncluded() {
        LocalDateTime kickoff = LocalDateTime.now(ZoneOffset.UTC).plusHours(2);
        assertTrue(PickService.notStartedTooLongAgo(game(kickoff, kickoff.toLocalDate())));
    }

    /** Матч, начавшийся час назад, ещё идёт: подбор его не показывает, но и не «просрочен». */
    @Test
    void gameStartedWithinTheWindowIsKept() {
        LocalDateTime kickoff = LocalDateTime.now(ZoneOffset.UTC).minusHours(1);
        assertTrue(PickService.notStartedTooLongAgo(game(kickoff, kickoff.toLocalDate())));
    }

    /**
     * У ручного импорта времени начала нет. Тогда смотрим на дату: матч вчерашнего дня
     * состоялся, а сегодняшний ещё может начаться.
     */
    @Test
    void withoutKickoffDateDecides() {
        assertTrue(PickService.notStartedTooLongAgo(game(null, LocalDate.now())));
        assertFalse(PickService.notStartedTooLongAgo(game(null, LocalDate.now().minusDays(1))));
    }
}