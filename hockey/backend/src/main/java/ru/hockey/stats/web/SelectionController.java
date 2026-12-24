package ru.hockey.stats.web;

import org.springframework.web.bind.annotation.*;
import ru.hockey.stats.service.SelectionService;
import ru.hockey.stats.service.SelectionService.SelectionRequest;
import ru.hockey.stats.web.dto.Dtos.MessageDto;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Отметки «в подбор» из статистики рынков метода.
 *
 * <p>Чекбокс в строке таблицы «Рынки метода» добавляет метод с этой ставкой в подбор
 * ставок и в прогнозы по чемпионату; снятие чекбокса убирает строку оттуда. Отдельного
 * хранилища настроек интерфейса здесь нет: отметка — это данные чемпионата, которые
 * должны переживать перезапуск сервера.
 */
@RestController
@RequestMapping("/api/selection")
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
public class SelectionController {

    private final SelectionService selectionService;

    public SelectionController(SelectionService selectionService) {
        this.selectionService = selectionService;
    }

    /** Отметки чемпионата: ключи ставок, по которым интерфейс сверяет чекбоксы. */
    @GetMapping
    public List<KeyDto> list(@RequestParam String league) {
        return selectionService.list(league).stream()
                .map(s -> new KeyDto(s.getMethod(), s.getMarket(), s.getSide(),
                        s.getLine(), s.getTeamRef()))
                .toList();
    }

    /**
     * Поставить или снять отметку. Тело — строка рынка из статистики плюс флаг
     * {@code selected}; ответ — актуальный список отметок чемпионата.
     */
    @PostMapping
    public Map<String, Object> toggle(@RequestBody SelectionRequest request) {
        selectionService.apply(request);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("league", request.league());
        out.put("items", list(request.league()));
        return out;
    }

    /** Снять все отметки чемпионата. */
    @DeleteMapping
    public MessageDto clear(@RequestParam String league) {
        selectionService.clear(league);
        return new MessageDto("отметки чемпиона " + league + " сняты");
    }

    /** Ключ ставки: метод + рынок + сторона + линия + команда. */
    public record KeyDto(String method, String market, String side,
                         java.math.BigDecimal line, String teamRef) {
    }
}