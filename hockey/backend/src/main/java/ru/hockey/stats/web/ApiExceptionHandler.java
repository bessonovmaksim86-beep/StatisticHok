package ru.hockey.stats.web;

import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import ru.hockey.stats.feed.HttpClientFeed;
import ru.hockey.stats.web.dto.Dtos.MessageDto;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<MessageDto> notFound(EntityNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new MessageDto(e.getMessage()));
    }

    /**
     * Запрос к несуществующему статическому ресурсу. Страницу постоянно опрашивают
     * посторонние клиенты (расширения браузера просят /notifications/active),
     * на валную ошибку сервера это не похоже — пишем debug, а не error.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<MessageDto> noResource(NoResourceFoundException e) {
        log.debug("Нет ресурса: {}", e.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new MessageDto("Не найдено: " + e.getResourcePath()));
    }

    /** Клиент закрыл соединение посреди ответа — писать ему уже некому, лог только debug. */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void aborted(AsyncRequestNotUsableException e) {
        log.debug("Соединение закрыто клиентом: {}", e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<MessageDto> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(new MessageDto(e.getMessage()));
    }

    /** Внешний источник недоступен — это не ошибка клиента, но и не успех сервера. */
    @ExceptionHandler(HttpClientFeed.FeedException.class)
    public ResponseEntity<MessageDto> feed(HttpClientFeed.FeedException e) {
        log.warn("Фид недоступен: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new MessageDto("Источник данных недоступен: " + e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<MessageDto> other(Exception e) {
        log.error("Необработанная ошибка", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new MessageDto(e.getClass().getSimpleName() + ": " + e.getMessage()));
    }
}
