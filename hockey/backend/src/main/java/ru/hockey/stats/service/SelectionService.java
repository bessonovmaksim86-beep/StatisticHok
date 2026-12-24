package ru.hockey.stats.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.domain.PickSelection;
import ru.hockey.stats.repo.PickSelectionRepository;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Отметки «в подбор» из статистики рынков.
 *
 * <p>Чекбокс в строке таблицы «Рынки метода» добавляет ставку в список чемпионата:
 * метод с этой ставкой начинает участвовать в подборе ставок и в прогнозах по этому
 * чемпионату, а не отмеченные строки в подбор, в прогнозы и в сравнение методов не
 * попадают.
 *
 * <p>Пустой список отметок означает «фильтра нет» — работают все источники. Это
 * сознательное решение: без него вкладка «Подбор» до первой отметки всегда была бы
 * пустой, и пользователь не понял бы, что именно нужно отметить.
 */
@Service
public class SelectionService {

    /**
     * Ключ ставки в статистике. Линия нормализуется (5.5 и 5.50 — одна линия),
     * пустая команда рынка матча превращается в пустую строку.
     */
    public record Key(String method, String market, String side, BigDecimal line, String teamRef) {

        public static Key of(String method, String market, String side,
                             BigDecimal line, String teamRef) {
            return new Key(method, market, side,
                    line == null ? BigDecimal.ZERO : line.stripTrailingZeros(),
                    teamRef == null ? "" : teamRef);
        }
    }

    /** Отметки одного чемпионата; {@code empty()} — фильтра нет, годятся все источники. */
    public record Selection(String league, Set<Key> keys) {

        public boolean isActive() {
            return !keys.isEmpty();
        }

        /** Разрешён ли источник (метод + его ставка) при этом наборе отметок. */
        public boolean allows(String method, String market, String side,
                              BigDecimal line, String teamRef) {
            return !isActive() || keys.contains(Key.of(method, market, side, line, teamRef));
        }
    }

    /** Отметка, которую шлёт интерфейс. */
    public record SelectionRequest(String league, String method, String market, String side,
                                   BigDecimal line, String teamRef, boolean selected) {
    }

    private final PickSelectionRepository repo;

    public SelectionService(PickSelectionRepository repo) {
        this.repo = repo;
    }

    /** Отметки чемпионата, готовые к проверке «попадает ли ставка». */
    @Transactional(readOnly = true)
    public Selection selection(String league) {
        if (league == null || league.isBlank()) {
            return new Selection("", Set.of());
        }
        Set<Key> keys = new LinkedHashSet<>();
        for (PickSelection s : repo.findByLeagueCode(league)) {
            keys.add(Key.of(s.getMethod(), s.getMarket(), s.getSide(), s.getLine(), s.getTeamRef()));
        }
        return new Selection(league, keys);
    }

    /** Строки отметок чемпионата — для отрисовки чекбоксов. */
    @Transactional(readOnly = true)
    public List<PickSelection> list(String league) {
        return league == null || league.isBlank() ? List.of() : repo.findByLeagueCode(league);
    }

    /** Поставить или снять отметку; возвращает отметку, актуальную после изменения. */
    @Transactional
    public Optional<PickSelection> apply(SelectionRequest request) {
        if (request == null || request.league() == null || request.league().isBlank()
                || request.method() == null || request.method().isBlank()
                || request.market() == null || request.market().isBlank()
                || request.side() == null || request.side().isBlank()
                || request.line() == null) {
            return Optional.empty();
        }
        String teamRef = blankToNull(request.teamRef());
        Optional<PickSelection> existing = repo.findByLeagueCodeAndMethodAndMarketAndSideAndLineAndTeamRef(
                request.league(), request.method(), request.market(), request.side(),
                request.line(), teamRef);
        if (request.selected()) {
            return Optional.of(existing.orElseGet(() -> {
                PickSelection s = new PickSelection();
                s.setLeagueCode(request.league());
                s.setMethod(request.method());
                s.setMarket(request.market());
                s.setSide(request.side());
                s.setLine(request.line());
                s.setTeamRef(teamRef);
                return repo.save(s);
            }));
        }
        existing.ifPresent(s -> repo.delete(s));
        return Optional.empty();
    }

    /** Снять все отметки чемпионата. */
    @Transactional
    public void clear(String league) {
        if (league == null || league.isBlank()) {
            return;
        }
        repo.deleteAll(repo.findByLeagueCode(league));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}