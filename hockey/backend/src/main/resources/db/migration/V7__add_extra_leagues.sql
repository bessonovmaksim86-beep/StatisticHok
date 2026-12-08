-- Лиги из старой БД (дамп Dump20260115): КХЛ, АХЛ, ВХЛ, SHL, SM-Liiga, DEL, NLA, Казахстан.
-- Источник MANUAL: эти лиги наполняются ручным импортом текста, автоматического фида нет.

INSERT INTO league (code, name, country, source) VALUES
('KHL',   'КХЛ',       'Россия',      'MANUAL'),
('AHL',   'АХЛ',       'США/Канада',  'MANUAL'),
('VHL',   'ВХЛ',       'Россия',      'MANUAL'),
('SHL',   'SHL',       'Швеция',      'MANUAL'),
('LIIGA', 'SM-Liiga',  'Финляндия',   'MANUAL'),
('DEL',   'DEL',       'Германия',    'MANUAL'),
('NLA',   'NLA',       'Швейцария',   'MANUAL'),
('KAZ',   'Казахстан', 'Казахстан',   'MANUAL')
ON DUPLICATE KEY UPDATE name = VALUES(name), country = VALUES(country);
