package ru.hockey.stats.web;

import org.springframework.web.bind.annotation.*;
import ru.hockey.stats.calc.Methods;
import ru.hockey.stats.service.DrawdownAlertService;

import java.util.List;

/**
 * Алерты по просадке: «текущая серия непопаданий сравнялась с рекордом метода или
 * отстала от него на одну».
 *
 * <p>Тот же расчёт используют веб-интерфейс и мобильное приложение: логика живёт на
 * сервере один раз, клиент только показывает результат.
 */
@RestController
@RequestMapping("/api/alerts")
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
public class AlertController {

    private final DrawdownAlertService alertService;

    public AlertController(DrawdownAlertService alertService) {
        this.alertService = alertService;
    }

    /**
     * Источники, по которым можно выбрать метод алерта: методы со страховками и
     * обратными вариантами плюс четыре стратегии на сериях.
     */
    @GetMapping("/methods")
    public List<String> methods() {
        return Methods.allSources();
    }

    /**
     * Алерты по методу в чемпионате.
     *
     * @param league код чемпионата (NHL, KHL, …)
     * @param method источник: «Метод1», «ОМетод1», «Март», …
     */
    @GetMapping("/drawdown")
    public List<DrawdownAlertService.Alert> drawdown(@RequestParam String league,
                                                     @RequestParam String method) {
        return alertService.alerts(league, method);
    }
}