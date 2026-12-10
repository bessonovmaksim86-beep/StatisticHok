-- Финская высшая лига (Liiga, бывшая SM-liiga) есть в дампе старой базы, но записана
-- там как «SM-лига» кириллицей, тогда как импортёр искал латинское «SM-Liiga». Из-за
-- этого все 344 матча и финские клубы попали в общую лигу OTHER, а LIIGA осталась пустой.
--
-- Миграция переносит финские клубы и матчи в LIIGA и склеивает клубные опечатки дампа:
-- один и тот же клуб записан двумя именами («СейПа» / «Сайпа», «Спорт Вааса» /
-- «Ваасан Спорт», «Эссят» / «Яссят», «Юкурит» / «Йукурит»). Без склейки форма команды
-- считалась бы по двум раздельным историям и портила прогнозы.

SET @liiga = (SELECT id FROM league WHERE code = 'LIIGA');
SET @other = (SELECT id FROM league WHERE code = 'OTHER');

-- 1. Матчи клубов-опечаток перевешиваем на основное имя.
UPDATE game g
    JOIN team dup ON dup.id = g.home_team_id AND dup.league_id = @other
    JOIN team main ON main.league_id = @other AND main.name = CASE dup.name
            WHEN 'СейПа' THEN 'Сайпа'
            WHEN 'Спорт Вааса' THEN 'Ваасан Спорт'
            WHEN 'Эссят' THEN 'Яссят'
            WHEN 'Юкурит' THEN 'Йукурит'
        END
SET g.home_team_id = main.id
WHERE dup.name IN ('СейПа', 'Спорт Вааса', 'Эссят', 'Юкурит');

UPDATE game g
    JOIN team dup ON dup.id = g.away_team_id AND dup.league_id = @other
    JOIN team main ON main.league_id = @other AND main.name = CASE dup.name
            WHEN 'СейПа' THEN 'Сайпа'
            WHEN 'Спорт Вааса' THEN 'Ваасан Спорт'
            WHEN 'Эссят' THEN 'Яссят'
            WHEN 'Юкурит' THEN 'Йукурит'
        END
SET g.away_team_id = main.id
WHERE dup.name IN ('СейПа', 'Спорт Вааса', 'Эссят', 'Юкурит');

-- 2. После склейки часть матчей стала дублями: тот же день и та же пара команд.
--    Периоды и котировки переносим на оставшийся матч (номер периода и ключ котировки
--    уникальны внутри матча, поэтому лишнее отсекает INSERT IGNORE).
INSERT IGNORE INTO game_period (game_id, period_no, home_goals, away_goals)
SELECT keep.id, p.period_no, p.home_goals, p.away_goals
FROM game drop_g
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
    JOIN game_period p ON p.game_id = drop_g.id
WHERE drop_g.league_id = @other;

INSERT IGNORE INTO odds_line (game_id, bookmaker, market, side, line, coef, team_ref, captured_at)
SELECT keep.id, o.bookmaker, o.market, o.side, o.line, o.coef, o.team_ref, o.captured_at
FROM game drop_g
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
    JOIN odds_line o ON o.game_id = drop_g.id
WHERE drop_g.league_id = @other;

-- Прогнозы дублирующего матча просто удаляем: они всё равно пересчитываются заново.
DELETE pr FROM prediction pr
    JOIN game drop_g ON drop_g.id = pr.game_id
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
WHERE drop_g.league_id = @other;

-- Сам дубликат матча удаляем, оставляя строку с меньшим id.
DELETE drop_g FROM game drop_g
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
WHERE drop_g.league_id = @other;

-- 3. Склеенные клубы без матчей больше не нужны.
DELETE t FROM team t
WHERE t.league_id = @other
  AND t.name IN ('СейПа', 'Спорт Вааса', 'Эссят', 'Юкурит')
  AND NOT EXISTS (SELECT 1 FROM game g WHERE g.home_team_id = t.id OR g.away_team_id = t.id);

-- 4. Финские клубы переводим в LIIGA (в ней пока никого нет, конфликта уникального имени нет).
UPDATE team t
    JOIN league l ON l.code = 'LIIGA'
SET t.league_id = l.id
WHERE t.league_id = @other
  AND t.name IN (
    'Таппара', 'Кярпят', 'Пеликанс', 'Ильвес', 'Сайпа', 'ХИФК', 'Хамеенлина',
    'КалПа', 'Йукурит', 'Киекко-Эспоо', 'Куку', 'Лукко', 'ТПС', 'ЮП', 'Яссят',
    'Ваасан Спорт', 'Коо Коо'
);

-- 5. Матчи, где обе команды уже в LIIGA, тоже переносим в неё.
UPDATE game g
    JOIN team h ON h.id = g.home_team_id
    JOIN team a ON a.id = g.away_team_id
    JOIN league l ON l.code = 'LIIGA'
SET g.league_id = l.id
WHERE g.league_id = @other
  AND h.league_id = l.id
  AND a.league_id = l.id;
