-- Статистика рынков хранится в разрезе сезона: «текущий сезон» и «прошлый сезон»
-- показываются отдельными графами, чтобы видеть, как смещается динамика метода.
-- Пустая строка — статистика, посчитанная до introduction разбивки (старые прогоны).

ALTER TABLE market_stat
    ADD COLUMN season VARCHAR(10) NOT NULL DEFAULT '' AFTER league_code;

CREATE INDEX idx_market_stat_season
    ON market_stat (league_code, method, market, side, line, season);
