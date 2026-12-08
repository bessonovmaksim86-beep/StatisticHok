-- V3 не сработал: колонка game_type добавлена тем же прогоном и на момент очистки была
-- NULL у всех строк, поэтому условие game_type NOT IN (2,3) не отбросило ничего.
-- Матчи сборных (Олимпийские игры 2026) остались в лиге NHL и портят форму клубов.
-- Клубы NHL в базе названы по-русски, сборные пришли из API латиницей, поэтому отсечение
-- по названиям безопасно: ни одно клубное имя не начинается с этих слов.
-- Временные таблицы не используем: MySQL запрещает открывать TEMPORARY TABLE дважды
-- в одном запросе (ошибка 137 Can't reopen table), поэтому везде DELETE ... JOIN.

DELETE gp FROM game_period gp
    JOIN game g ON g.id = gp.game_id
    JOIN team t ON t.id = g.home_team_id OR t.id = g.away_team_id
WHERE t.name REGEXP '^(Canada|Czechia|Denmark|Finland|France|Germany|Italy|Latvia|Slovakia|Sweden|Switzerland|USA)';

DELETE ol FROM odds_line ol
    JOIN game g ON g.id = ol.game_id
    JOIN team t ON t.id = g.home_team_id OR t.id = g.away_team_id
WHERE t.name REGEXP '^(Canada|Czechia|Denmark|Finland|France|Germany|Italy|Latvia|Slovakia|Sweden|Switzerland|USA)';

DELETE p FROM prediction p
    JOIN game g ON g.id = p.game_id
    JOIN team t ON t.id = g.home_team_id OR t.id = g.away_team_id
WHERE t.name REGEXP '^(Canada|Czechia|Denmark|Finland|France|Germany|Italy|Latvia|Slovakia|Sweden|Switzerland|USA)';

DELETE g FROM game g
    JOIN team t ON t.id = g.home_team_id OR t.id = g.away_team_id
WHERE t.name REGEXP '^(Canada|Czechia|Denmark|Finland|France|Germany|Italy|Latvia|Slovakia|Sweden|Switzerland|USA)';

DELETE t FROM team t
WHERE t.name REGEXP '^(Canada|Czechia|Denmark|Finland|France|Germany|Italy|Latvia|Slovakia|Sweden|Switzerland|USA)';
