-- Объединение дубликата лиги НХЛ (кириллица) с NHL (латиница).
--
-- Исторически дамп старой базы хранил одну и ту же лигу двумя записями: NHL и «НХЛ».
-- Из-за этого Дашборд показывал два чемпионата, а статистика рынков и подбор ставок
-- дробились между ними.
--
-- Ключевая особенность данных: у клубов лиг разные строки в `team`, но одинаковые имена
-- (30 клубов). Поэтому нельзя просто пересадить командам league_id = NHL — уникальный
-- ключ uk_team_league_name (league_id, name) не даст этого сделать. Вместо этого матчи
-- «НХЛ» переезжают на уже существующие записи клубов NHL, а дублирующиеся строки
-- `team` удаляются.
--
-- Порядок шагов задают уникальные ключи схемы:
--
--   1. сопоставляем клубы «НХЛ» с клубами NHL по нормализованному имени;
--   2. пересаживаем матчи «НХЛ» на клубы NHL. Делать это надо раньше дедупликации:
--      пока у лиг разные строки `team`, одинаковый матч выглядит как два разных
--      (play_date, home_team_id, away_team_id) и дубликат не находится;
--   3. удаляем дубликаты матчей — uk_game_matchup (league_id, play_date, home_team_id,
--      away_team_id) не даст перенести матч, если его копия уже лежит в NHL;
--   4. переносим league_id;
--   5. и только потом удаляем клубы и саму лигу — на них ещё ссылаются внешние ключи.
--
-- Миграция повторна по смыслу: если лиги «НХЛ» уже нет, шаги 1–5 ничего не находят.

-- ---------------------------------------------------------------------------
-- 1. Куда переезжает каждый клуб «НХЛ»: запись того же клуба в лиге NHL.
--
-- Имена совпадают не всегда побайтово: в лиге NHL встречаются «Калгари Флэймз» и
-- «Торонто Мэйпл Лифс», а в «НХЛ» — «Калгари Флеймз» и «Торонто Мейпл Лифс». Разница в
-- одной букве (э/е, ё/е), поэтому сравниваем имена после нормализации.
-- ---------------------------------------------------------------------------

CREATE TEMPORARY TABLE tmp_team_map (
    old_id BIGINT NOT NULL,
    new_id BIGINT NOT NULL,
    PRIMARY KEY (old_id)
);

INSERT INTO tmp_team_map (old_id, new_id)
SELECT t.id,
       (SELECT n.id FROM team n
        WHERE REPLACE(REPLACE(LOWER(n.name), 'э', 'е'), 'ё', 'е')
            = REPLACE(REPLACE(LOWER(t.name), 'э', 'е'), 'ё', 'е')
          AND n.league_id = (SELECT id FROM league WHERE code = 'NHL')
        ORDER BY n.id LIMIT 1)
FROM team t
JOIN league l ON l.id = t.league_id AND l.code = 'НХЛ';

-- ---------------------------------------------------------------------------
-- 2. Матчи «НХЛ» пересаживаются на клубы NHL.
--
-- Внешний идентификатор обнуляем сразу: uk_game_external уникален глобально, и
-- совпадение с записью NHL API сломало бы перенос.
-- ---------------------------------------------------------------------------

UPDATE game g
JOIN league l ON l.id = g.league_id AND l.code = 'НХЛ'
SET g.external_id = NULL;

UPDATE game g
JOIN tmp_team_map m ON m.old_id = g.home_team_id
SET g.home_team_id = m.new_id;

UPDATE game g
JOIN tmp_team_map m ON m.old_id = g.away_team_id
SET g.away_team_id = m.new_id;

-- ---------------------------------------------------------------------------
-- 3. Дубликаты матчей: одна и та же пара клубов в один день встречается дважды.
--
-- Теперь, когда клубы общие, такой дубликат ищется во всей базе — в том числе между
-- «НХЛ» и NHL, где совпадает больше всего.
--
-- Победителя выбираем по ценности строки: сначала та, где есть счёт по периодам (без
-- него матч не участвует в расчёте методов по периодам), затем привязка к фиду, затем
-- котировки (их нельзя восстановить), затем сыгранная, затем самая ранняя.
--
-- Промежуточная таблица нужна потому, что MySQL запрещает и удалять, и читать одну и
-- ту же таблицу в одном выражении. Победителя группы отдаёт FIRST_VALUE, иначе
-- пришлось бы соединять таблицу саму с собой, а временную таблицу MySQL разрешает
-- открывать в запросе только один раз.
-- ---------------------------------------------------------------------------

CREATE TEMPORARY TABLE tmp_game_dup (
    keep_id   BIGINT NOT NULL,
    delete_id BIGINT NOT NULL,
    PRIMARY KEY (delete_id)
);

INSERT INTO tmp_game_dup (keep_id, delete_id)
SELECT first_id, game_id
FROM (
    SELECT game_id,
           FIRST_VALUE(game_id) OVER w AS first_id,
           ROW_NUMBER()        OVER w AS rn
    FROM (
        SELECT g.id AS game_id,
               CONCAT(g.play_date, '|', g.home_team_id, '|', g.away_team_id) AS grp,
               (SELECT COUNT(*) FROM game_period p WHERE p.game_id = g.id)   AS periods,
               (g.external_id IS NOT NULL)                                  AS has_external,
               (SELECT COUNT(*) FROM odds_line o WHERE o.game_id = g.id)     AS odds,
               (g.status = 'FINAL')                                         AS finished
        FROM game g
    ) s
    WINDOW w AS (PARTITION BY grp
                 ORDER BY periods DESC, has_external DESC, odds DESC, finished DESC, game_id ASC)
) r
WHERE rn > 1;

-- Котировки, прогнозы и счета по периодам удалятся каскадно по своим внешним ключам.
DELETE g FROM game g
JOIN tmp_game_dup t ON t.delete_id = g.id;

DROP TEMPORARY TABLE tmp_game_dup;

-- ---------------------------------------------------------------------------
-- 4. Матчи «НХЛ» переходят в лигу NHL.
-- ---------------------------------------------------------------------------

UPDATE game g
JOIN league l ON l.id = g.league_id AND l.code = 'НХЛ'
SET g.league_id = (SELECT id FROM league WHERE code = 'NHL');

-- ---------------------------------------------------------------------------
-- 5. Счётчики и отборы, где лига записана кодом, а не ссылкой.
-- ---------------------------------------------------------------------------

UPDATE market_stat    SET league_code = 'NHL' WHERE league_code = 'НХЛ';
UPDATE pick_selection SET league_code = 'NHL' WHERE league_code = 'НХЛ';
UPDATE calc_run       SET league_code = 'NHL' WHERE league_code = 'НХЛ';

-- ---------------------------------------------------------------------------
-- 6. Клубы и лига «НХЛ» удаляются, у оставшейся лиги — русское имя.
-- ---------------------------------------------------------------------------

DELETE t FROM team t
JOIN league l ON l.id = t.league_id AND l.code = 'НХЛ';

DELETE FROM league WHERE code = 'НХЛ';

UPDATE league SET name = 'НХЛ' WHERE code = 'NHL';