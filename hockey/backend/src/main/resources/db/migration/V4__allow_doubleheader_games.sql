-- В хоккее одна и та же пара команд может сыграть дважды в один день (сдвоенные матчи
-- предсезонки, спаренные встречи). Уникальный ключ по (лига, дата, хозяева, гости)
-- отклонял второй матч, и загрузка сезона теряла игры с ошибкой Duplicate entry.
-- Единственности достаточно по external_id, поэтому matchup остаётся обычным индексом.

ALTER TABLE game DROP INDEX uk_game_matchup;
CREATE INDEX idx_game_matchup ON game (league_id, play_date, home_team_id, away_team_id);
