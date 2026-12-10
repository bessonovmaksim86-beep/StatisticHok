-- В дампе KooKoo (Коувола) записан двумя именами: «Куку» (36 матчей) и «Коо Коо»
-- (11 матчей), причём часть матчей продублирована под обоими названиями. Архив
-- line4bet.ru подписывает клуб «КооКоо». Склеиваем историю в один клуб, иначе форма
-- команды считается по двум обрезанным выборкам, а сопоставление котировок теряет матчи.

SET @liiga = (SELECT id FROM league WHERE code = 'LIIGA');

-- 1. Матчи «Куку» перевешиваем на «Коо Коо».
UPDATE game g
    JOIN team dup ON dup.id = g.home_team_id AND dup.league_id = @liiga AND dup.name = 'Куку'
    JOIN team main ON main.league_id = @liiga AND main.name = 'Коо Коо'
SET g.home_team_id = main.id;

UPDATE game g
    JOIN team dup ON dup.id = g.away_team_id AND dup.league_id = @liiga AND dup.name = 'Куку'
    JOIN team main ON main.league_id = @liiga AND main.name = 'Коо Коо'
SET g.away_team_id = main.id;

-- 2. Матчи, ставшие дублями (тот же день и та же пара), схлопываем: периоды и котировки
--    переносим на строку с меньшим id, прогнозы дубликата просто удаляем.
INSERT IGNORE INTO game_period (game_id, period_no, home_goals, away_goals)
SELECT keep.id, p.period_no, p.home_goals, p.away_goals
FROM game drop_g
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
    JOIN game_period p ON p.game_id = drop_g.id
WHERE drop_g.league_id = @liiga;

INSERT IGNORE INTO odds_line (game_id, bookmaker, market, side, line, coef, team_ref, captured_at)
SELECT keep.id, o.bookmaker, o.market, o.side, o.line, o.coef, o.team_ref, o.captured_at
FROM game drop_g
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
    JOIN odds_line o ON o.game_id = drop_g.id
WHERE drop_g.league_id = @liiga;

DELETE pr FROM prediction pr
    JOIN game drop_g ON drop_g.id = pr.game_id
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
WHERE drop_g.league_id = @liiga;

DELETE drop_g FROM game drop_g
    JOIN game keep ON keep.league_id = drop_g.league_id
        AND keep.play_date = drop_g.play_date
        AND keep.home_team_id = drop_g.home_team_id
        AND keep.away_team_id = drop_g.away_team_id
        AND keep.id < drop_g.id
WHERE drop_g.league_id = @liiga;

-- 3. Опустевший «Куку» удаляем.
DELETE t FROM team t
WHERE t.league_id = @liiga
  AND t.name = 'Куку'
  AND NOT EXISTS (SELECT 1 FROM game g WHERE g.home_team_id = t.id OR g.away_team_id = t.id);
