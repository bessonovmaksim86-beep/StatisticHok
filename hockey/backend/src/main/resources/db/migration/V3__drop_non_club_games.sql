-- До появления фильтра по game_type в базу успели попасть матчи сборных
-- (Олимпиада 2026, gameType 9) и предсезонные игры. Они искажают форму клубов,
-- поэтому удаляем их вместе с привязанными периодами и коэффициентами.

-- Сначала запоминаем id «мусорных» матчей, у которых тип турнира известен и не клубный.
CREATE TEMPORARY TABLE IF NOT EXISTS tmp_non_club_game AS
SELECT id FROM game WHERE game_type IS NOT NULL AND game_type NOT IN (2, 3);

DELETE FROM odds_line WHERE game_id IN (SELECT id FROM tmp_non_club_game);
DELETE FROM prediction WHERE game_id IN (SELECT id FROM tmp_non_club_game);
DELETE FROM game_period WHERE game_id IN (SELECT id FROM tmp_non_club_game);
DELETE FROM game WHERE id IN (SELECT id FROM tmp_non_club_game);

DROP TEMPORARY TABLE IF EXISTS tmp_non_club_game;

-- Команды, которые остались без единого матча (те самые сборные), больше не нужны:
-- они засоряют список и участвуют в счётчике «команд» на дашборде.
DELETE t FROM team t
LEFT JOIN game gh ON gh.home_team_id = t.id
LEFT JOIN game ga ON ga.away_team_id = t.id
WHERE gh.id IS NULL AND ga.id IS NULL;

-- Пересчёт, сделанный до чистки, больше не соответствует данным — помечаем его.
UPDATE calc_run SET message = CONCAT(COALESCE(message, ''), ' [до очистки от матчей сборных]')
WHERE status = 'DONE';
