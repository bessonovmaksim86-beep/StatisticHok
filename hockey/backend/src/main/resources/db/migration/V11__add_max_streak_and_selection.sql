-- Максимальная серия проигранных подряд матчей по методу и его рынку: видно, какова
-- худшая полоса на истории, и эту же просадку показываем в подборе и прогнозе.
ALTER TABLE market_stat
    ADD COLUMN max_streak INT NOT NULL DEFAULT 0 AFTER pushes;

ALTER TABLE prediction
    ADD COLUMN max_streak INT NOT NULL DEFAULT 0 AFTER samples;

-- Отметки «в подбор» из таблицы рынков метода: чекбокс в каждой строке статистики.
-- Отмеченная строка = конкретный чемпионат + метод + рынок + сторона + линия + команда;
-- только такие строки попадают в подбор ставок и в прогнозы, остальные игнорируются.
CREATE TABLE pick_selection (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    league_code VARCHAR(20)  NOT NULL,
    method      VARCHAR(20)  NOT NULL,
    market      VARCHAR(20)  NOT NULL,
    side        VARCHAR(10)  NOT NULL,
    line        DECIMAL(5, 2) NOT NULL,
    team_ref    VARCHAR(10)  NULL COMMENT 'HOME/AWAY для рынков одной команды, NULL для рынка матча',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_selection_key (league_code, method, market, side, line, team_ref)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;