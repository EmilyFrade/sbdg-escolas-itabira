-- Carga dos CSV tratados (geometria em EWKT) com \copy.
-- Opcional: a aplicação já faz esta mesma carga sozinha ao subir com o banco vazio
-- (CargaInicialService). Use este arquivo só para carregar pelo psql.
-- Origem: github.com/marcio-paiva/base-geografica-educacao (sql/carga.sql).
-- As tabelas de dominio sao preenchidas pela migration V3.
-- Rode depois que o Flyway aplicar as migrations, com as tabelas espaciais vazias:
--   docker compose exec -w /seed db psql -U sbdg -d sbdg -f carga.sql
-- Com psql instalado na maquina, execute a partir da pasta db/seed:
--   psql -h localhost -U sbdg -d sbdg -f carga.sql
\set ON_ERROR_STOP on
\encoding UTF8

\copy municipio (cod_ibge, nome, uf, regiao_imediata, area_km2, populacao, geom) FROM 'dados/tratados/municipio.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')
\copy escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao, localizacao, endereco, bairro, cep, geom) FROM 'dados/tratados/escola.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')
\copy trecho_rodoviario (id_trecho, cod_ibge, codigo, codigo_snv, tipo_trecho, local_inicial, local_final, cod_jurisdicao, cod_superficie, extensao_km, geom) FROM 'dados/tratados/trecho_rodoviario.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')

ANALYZE;
