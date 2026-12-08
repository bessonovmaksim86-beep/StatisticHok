-- У матчей NHL внешний идентификатор кодирует тип турнира символами 5-6:
-- 01 — предсезонка, 02 — регулярный чемпионат, 03 — плей-офф, 09 — Олимпийские игры.
-- До появления фильтра по gameType предсезонные игры уже попали в базу с game_type = NULL
-- и участвовали в расчёте формы клубов. Оставляем только регулярку и плей-офф.
-- Временные таблицы не используем (MySQL ошибка 137), только DELETE ... JOIN.

DELETE gp FROM game_period gp
    JOIN game g ON g.id = gp.game_id
    JOIN league l ON l.id = g.league_id
WHERE l.code = 'NHL' AND g.external_id IS NOT NULL
  AND CHAR_LENGTH(g.external_id) >= 6
  AND SUBSTRING(g.external_id, 5, 2) NOT IN ('02', '03');

DELETE ol FROM odds_line ol
    JOIN game g ON g.id = ol.game_id
    JOIN league l ON l.id = g.league_id
WHERE l.code = 'NHL' AND g.external_id IS NOT NULL
  AND CHAR_LENGTH(g.external_id) >= 6
  AND SUBSTRING(g.external_id, 5, 2) NOT IN ('02', '03');

DELETE p FROM prediction p
    JOIN game g ON g.id = p.game_id
    JOIN league l ON l.id = g.league_id
WHERE l.code = 'NHL' AND g.external_id IS NOT NULL
  AND CHAR_LENGTH(g.external_id) >= 6
  AND SUBSTRING(g.external_id, 5, 2) NOT IN ('02', '03');

DELETE g FROM game g
    JOIN league l ON l.id = g.league_id
WHERE l.code = 'NHL' AND g.external_id IS NOT NULL
  AND CHAR_LENGTH(g.external_id) >= 6
  AND SUBSTRING(g.external_id, 5, 2) NOT IN ('02', '03');

-- Команды, оставшиеся без единого матча.
DELETE t FROM team t
    LEFT JOIN game gh ON gh.home_team_id = t.id
    LEFT JOIN game ga ON ga.away_team_id = t.id
WHERE gh.id IS NULL AND ga.id IS NULL;
