-- NHL API отдаёт в одном календаре клубный сезон и сторонние турниры:
-- gameType 1 = предсезонка, 2 = регулярный чемпионат, 3 = плей-офф, 9 = Олимпийские игры.
-- Матчи сборных (gameType 9) попадали в ту же лигу и портили форму клубов,
-- поэтому тип соревнования храним и в расчёт берём только клубные игры.

ALTER TABLE game
    ADD COLUMN game_type INT NULL AFTER source;

CREATE INDEX idx_game_type ON game (league_id, game_type);
