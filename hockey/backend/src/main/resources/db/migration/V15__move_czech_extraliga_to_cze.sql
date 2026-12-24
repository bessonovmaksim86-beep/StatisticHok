-- Чешская Экстралига лежала в общей лиге OTHER: импортёр старой базы не знал кода
-- чешского чемпионата и складывал все его матчи в «прочее». Из-за этого у лиги не было
-- ни отдельной формы команд, ни отдельного расчёта рынков — в интерфейсе её просто
-- не было видно, хотя 270 матчей и 14 клубов в базе уже есть.
--
-- Миграция заводит код CZE, переводит в него все команды OTHER и переносит их матчи.
-- OTHER после этого остаётся пустой заготовкой под будущие «прочие» турниры.

INSERT INTO league (code, name, country, source) VALUES
('CZE', 'Чешская экстралига', 'Чехия', 'MANUAL')
ON DUPLICATE KEY UPDATE name = VALUES(name), country = VALUES(country);

SET @cze = (SELECT id FROM league WHERE code = 'CZE');
SET @other = (SELECT id FROM league WHERE code = 'OTHER');

-- 1. Матчи: лига определяется командами, поэтому переносим до команд — так проще
--    не потерять ни одной игры, если команда уже была переведена раньше.
UPDATE game g
    JOIN team h ON h.id = g.home_team_id
    JOIN team a ON a.id = g.away_team_id
SET g.league_id = @cze
WHERE g.league_id = @other
  AND h.league_id = @other
  AND a.league_id = @other;

-- 2. Команды. Уникальность имени в базе — в пределах лиги, поэтому перенос
--    не конфликтует с клубами других чемпионатов.
UPDATE team t
SET t.league_id = @cze
WHERE t.league_id = @other
  AND EXISTS (SELECT 1 FROM game g WHERE g.home_team_id = t.id OR g.away_team_id = t.id);
