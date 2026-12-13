-- Dados sintéticos dos testes de integração (só existem no classpath de teste).
-- Dois municípios quadrados lado a lado, duas rodovias e quatro escolas em posições
-- conhecidas, para que os resultados esperados possam ser conferidos à mão.
--
--   lat -19.60 +-----------------------+-----------------------+
--              |  A: Itabira (3131703) | B: João Monlevade     |
--              |                       |   E4 . MG-129 (IMP)   |
--   lat -19.65 |  -- BR-381 (PAV) --   |                       |
--              |       E1              |                       |
--              |       E2              |       E3              |
--   lat -19.70 +-----------------------+-----------------------+
--          lon -43.30              -43.20                  -43.10

INSERT INTO municipio (cod_ibge, nome, uf, regiao_imediata, area_km2, populacao, geom) VALUES
    (3131703, 'Itabira', 'MG', 'Itabira', 116, 100000,
     ST_GeomFromText('MULTIPOLYGON(((-43.30 -19.70, -43.20 -19.70, -43.20 -19.60, -43.30 -19.60, -43.30 -19.70)))', 4674)),
    (3136207, 'João Monlevade', 'MG', 'João Monlevade', 116, 80000,
     ST_GeomFromText('MULTIPOLYGON(((-43.20 -19.70, -43.10 -19.70, -43.10 -19.60, -43.20 -19.60, -43.20 -19.70)))', 4674));

-- extensao_km é recalculada pela trigger da V2; o valor informado só cumpre o NOT NULL
INSERT INTO trecho_rodoviario (id_trecho, cod_ibge, codigo, cod_jurisdicao, cod_superficie, extensao_km, geom) VALUES
    (1, 3131703, 'BR-381', 'F', 'PAV', 1,
     ST_GeomFromText('MULTILINESTRING((-43.29 -19.65, -43.21 -19.65))', 4674)),
    (2, 3136207, 'MG-129', 'E', 'IMP', 1,
     ST_GeomFromText('MULTILINESTRING((-43.19 -19.62, -43.11 -19.62))', 4674));

INSERT INTO escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao, localizacao, endereco, geom) VALUES
    (31000001, 'E1 perto da BR-381', 3131703, 3, 1, 'urbana', 'Rua 1', ST_GeomFromText('POINT(-43.25 -19.655)', 4674)),
    (31000002, 'E2 rural de Itabira', 3131703, 2, 1, 'rural', 'Rua 2', ST_GeomFromText('POINT(-43.25 -19.69)', 4674)),
    (31000003, 'E3 rural isolada', 3136207, 4, 1, 'rural', 'Rua 3', ST_GeomFromText('POINT(-43.15 -19.69)', 4674)),
    (31000004, 'E4 perto da MG-129', 3136207, 3, 1, 'urbana', 'Rua 4', ST_GeomFromText('POINT(-43.15 -19.621)', 4674));
