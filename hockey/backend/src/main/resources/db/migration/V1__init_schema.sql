-- Нормализованная схема вместо rune.new_table (100+ колонок) и rune.cash (toString в varchar).
-- Старая база `rune` остаётся нетронутой, данные из неё заносятся отдельным импортером.

CREATE TABLE league (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(20)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    country     VARCHAR(50)  NULL,
    source      VARCHAR(20)  NOT NULL DEFAULT 'MANUAL',
    PRIMARY KEY (id),
    UNIQUE KEY uk_league_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE team (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    league_id   BIGINT       NOT NULL,
    name        VARCHAR(120) NOT NULL,
    short_name  VARCHAR(10)  NULL,
    external_id VARCHAR(40)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_team_league_name (league_id, name),
    KEY idx_team_external (external_id),
    CONSTRAINT fk_team_league FOREIGN KEY (league_id) REFERENCES league (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Один матч = одна строка. Статус FINAL/ SCHEDULED решает участвует ли матч в расчёте.
CREATE TABLE game (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    league_id     BIGINT      NOT NULL,
    season        VARCHAR(10) NOT NULL,
    play_date     DATE        NOT NULL,
    kickoff_at    DATETIME    NULL,
    home_team_id  BIGINT      NOT NULL,
    away_team_id  BIGINT      NOT NULL,
    home_score    INT         NULL,
    away_score    INT         NULL,
    status        VARCHAR(12) NOT NULL DEFAULT 'SCHEDULED',
    period_type   VARCHAR(8)  NULL COMMENT 'REG / OT / SO',
    source        VARCHAR(20) NOT NULL DEFAULT 'MANUAL',
    external_id   VARCHAR(40) NULL,
    created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_game_external (external_id),
    UNIQUE KEY uk_game_matchup (league_id, play_date, home_team_id, away_team_id),
    KEY idx_game_date (play_date),
    KEY idx_game_home (home_team_id, play_date),
    KEY idx_game_away (away_team_id, play_date),
    CONSTRAINT fk_game_league FOREIGN KEY (league_id) REFERENCES league (id),
    CONSTRAINT fk_game_home FOREIGN KEY (home_team_id) REFERENCES team (id),
    CONSTRAINT fk_game_away FOREIGN KEY (away_team_id) REFERENCES team (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Счёт по периодам вместо жёстких колонок c1p1..c2p4: плей-офф и овертаймы больше не ломают модель.
CREATE TABLE game_period (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    game_id     BIGINT NOT NULL,
    period_no   INT    NOT NULL,
    home_goals  INT    NOT NULL DEFAULT 0,
    away_goals  INT    NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_period (game_id, period_no),
    CONSTRAINT fk_period_game FOREIGN KEY (game_id) REFERENCES game (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Коэффициенты: long-таблица вместо 70 однотипных колонок.
-- market: TOTAL | TEAM_TOTAL | HANDICAP ; side: OVER | UNDER | HOME | AWAY
CREATE TABLE odds_line (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    game_id     BIGINT        NOT NULL,
    bookmaker   VARCHAR(40)   NOT NULL DEFAULT 'MANUAL',
    market      VARCHAR(20)   NOT NULL,
    side        VARCHAR(10)   NOT NULL,
    line        DECIMAL(5, 2) NOT NULL,
    coef        DECIMAL(6, 3) NOT NULL,
    team_ref    VARCHAR(10)   NULL COMMENT 'HOME/AWAY для рынков одной команды',
    captured_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_odds (game_id, bookmaker, market, side, line, team_ref),
    KEY idx_odds_game (game_id),
    CONSTRAINT fk_odds_game FOREIGN KEY (game_id) REFERENCES game (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- История запусков расчёта (заменяет rune.cash с time в varchar).
CREATE TABLE calc_run (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    league_code  VARCHAR(20) NOT NULL,
    method       VARCHAR(20) NOT NULL,
    window_size  INT         NOT NULL,
    started_at   DATETIME    NOT NULL,
    finished_at  DATETIME    NULL,
    games_total  INT         NOT NULL DEFAULT 0,
    status       VARCHAR(12) NOT NULL DEFAULT 'RUNNING',
    message      VARCHAR(500) NULL,
    PRIMARY KEY (id),
    KEY idx_run_league_method (league_code, method, started_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Накопленная статистика рынка: win/lose/push + ROI. То, что раньше писалось toString() в cashcol.
CREATE TABLE market_stat (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    calc_run_id BIGINT       NOT NULL,
    league_code VARCHAR(20)  NOT NULL,
    method      VARCHAR(20)  NOT NULL,
    market      VARCHAR(20)  NOT NULL,
    side        VARCHAR(10)  NOT NULL,
    line        DECIMAL(5, 2) NOT NULL,
    team_ref    VARCHAR(10)  NULL COMMENT 'HOME/AWAY для рынков одной команды, NULL для рынка матча',
    wins        INT          NOT NULL DEFAULT 0,
    losses      INT          NOT NULL DEFAULT 0,
    pushes      INT          NOT NULL DEFAULT 0,
    roi         DECIMAL(8, 4) NOT NULL DEFAULT 0,
    avg_coef    DECIMAL(6, 3) NULL,
    PRIMARY KEY (id),
    KEY idx_stat_run (calc_run_id),
    KEY idx_stat_lookup (league_code, method, market, side, line),
    CONSTRAINT fk_stat_run FOREIGN KEY (calc_run_id) REFERENCES calc_run (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Прогнозы на конкретные матчи, отобранные по порогам (мин. матчей, мин. ROI).
CREATE TABLE prediction (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    calc_run_id BIGINT        NOT NULL,
    game_id     BIGINT        NOT NULL,
    method      VARCHAR(20)   NOT NULL,
    market      VARCHAR(20)   NOT NULL,
    side        VARCHAR(10)   NOT NULL,
    line        DECIMAL(5, 2) NOT NULL,
    expected    DECIMAL(6, 3) NULL COMMENT 'расчётное значение (напр. ожидаемый тотал команды)',
    hit_rate    DECIMAL(6, 2) NULL COMMENT 'историческая доля проходов, %',
    roi         DECIMAL(8, 4) NULL,
    samples     INT           NOT NULL DEFAULT 0,
    note        VARCHAR(300)  NULL,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_pred_run (calc_run_id),
    KEY idx_pred_game (game_id),
    CONSTRAINT fk_pred_run FOREIGN KEY (calc_run_id) REFERENCES calc_run (id) ON DELETE CASCADE,
    CONSTRAINT fk_pred_game FOREIGN KEY (game_id) REFERENCES game (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
