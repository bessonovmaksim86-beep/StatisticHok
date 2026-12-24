-- Просадка по рынку: насколько счёт (в единицах ставки) уходил ниже своего максимума.
-- В market_stat уже есть max_streak — это серия проигранных матчей подряд, но она не
-- учитывает коэффициент: десять проигрышей по 1.2 и по 2.5 бьют по банку по-разному.
-- Просадка считается по кривой прибыли flat-ставок:
--   equity += coef - 1 при выигрыше, equity -= 1 при проигрыше;
--   peak   = максимум equity за историю;
--   просадка = peak - equity.
-- current_drawdown — просадка на конец истории (насколько ставка «сидит» сейчас),
-- max_drawdown — худшая просадка за историю. Оба значения положительные, 0 = без просадки.
ALTER TABLE market_stat
    ADD COLUMN current_drawdown DECIMAL(8, 3) NOT NULL DEFAULT 0 AFTER max_streak,
    ADD COLUMN max_drawdown DECIMAL(8, 3) NOT NULL DEFAULT 0 AFTER current_drawdown;
