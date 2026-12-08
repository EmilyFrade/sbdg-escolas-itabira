-- V3: valores fixos das tabelas de dominio, necessarios para o cadastro
-- funcionar mesmo sem a carga de teste (db/seed/carga.sql).

INSERT INTO dominio_dependencia (cod_dependencia, descricao) VALUES
    (1, 'Federal'),
    (2, 'Estadual'),
    (3, 'Municipal'),
    (4, 'Privada');

INSERT INTO dominio_situacao (cod_situacao, descricao) VALUES
    (1, 'Em atividade'),
    (2, 'Paralisada'),
    (3, 'Extinta (ano do Censo)');

INSERT INTO dominio_jurisdicao (cod_jurisdicao, descricao) VALUES
    ('F', 'Federal'),
    ('E', 'Estadual'),
    ('N', 'Não informada');

INSERT INTO dominio_superficie (cod_superficie, descricao) VALUES
    ('PAV', 'Pavimentada'),
    ('DUP', 'Pavimentada duplicada'),
    ('IMP', 'Implantada (sem pavimento)'),
    ('LEN', 'Leito natural'),
    ('PLA', 'Planejada'),
    ('EOP', 'Em obras de pavimentação'),
    ('EOD', 'Em obras de duplicação'),
    ('N',   'Não informada');
