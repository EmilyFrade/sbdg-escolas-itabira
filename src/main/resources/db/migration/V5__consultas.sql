-- V5: apoio às consultas e análises espaciais (Integrante 4).
-- Referências: Base de Conhecimento, seções 9 (DE-9IM), 14.3 (GEOMETRY × GEOGRAPHY),
-- 14.4 (tipos de consultas) e 14.5 (consultas complementares e índice espacial).

-- ---------------------------------------------------------------------------
-- Índices espaciais de expressão (Base, seções 14.3 e 14.5)
--
-- As medidas em metros usam o cast para GEOGRAPHY, como em
-- ST_DWithin(c.geom::geography, l.geom::geography, 500) (seção 14.5). O índice GiST
-- da V1 é sobre geom (GEOMETRY) e não atende a expressão geom::geography; sem
-- estes índices o PostgreSQL percorre a tabela inteira (seq scan) a cada consulta.
-- Medido antes desta migration: "escolas a até 2 km da BR-381" levou 4,8 s.
-- ---------------------------------------------------------------------------
CREATE INDEX idx_escola_geog ON escola USING GIST ((geom::geography));
CREATE INDEX idx_trecho_geog ON trecho_rodoviario USING GIST ((geom::geography));
CREATE INDEX idx_trecho_codigo ON trecho_rodoviario (codigo);

-- ---------------------------------------------------------------------------
-- Agregação por área (Base, seção 14.4: SELECT–PROJECT–JOIN–GROUP BY; seção 14.5:
-- "contagem de ocorrências por bairro", ponto-em-polígono).
--
-- A junção é espacial, e não pelo atributo cod_ibge:
--   escolas: ST_Covers(município, escola), o mesmo "contido em" da RT (seção 10);
--   rodovias: ST_Length(ST_Intersection(trecho, município)::geography), em km.
-- Pavimentada = PAV, DUP ou EOD (em obras de duplicação: já tem pavimento).
-- A área vem da geometria (ST_Area com GEOGRAPHY, em m²), e não do atributo area_km2.
-- ---------------------------------------------------------------------------
CREATE VIEW vw_indicadores_municipio AS
SELECT m.cod_ibge,
       m.nome,
       m.populacao,
       round((ST_Area(m.geom::geography) / 1e6)::numeric, 1)                          AS area_km2,
       coalesce(e.escolas, 0)                                                         AS escolas,
       coalesce(e.em_atividade, 0)                                                    AS em_atividade,
       coalesce(e.rurais, 0)                                                          AS rurais,
       coalesce(e.federais, 0)                                                        AS federais,
       coalesce(e.estaduais, 0)                                                       AS estaduais,
       coalesce(e.municipais, 0)                                                      AS municipais,
       coalesce(e.privadas, 0)                                                        AS privadas,
       round((coalesce(e.escolas, 0) / (ST_Area(m.geom::geography) / 1e8))::numeric, 2) AS escolas_100km2,
       round((coalesce(e.escolas, 0) * 10000.0 / nullif(m.populacao, 0))::numeric, 2) AS escolas_10mil_hab,
       round(coalesce(r.km_rodovia, 0)::numeric, 1)                                   AS km_rodovia,
       round(coalesce(r.km_pavimentada, 0)::numeric, 1)                               AS km_pavimentada,
       m.geom
FROM municipio m
LEFT JOIN LATERAL (
    SELECT count(*)                                         AS escolas,
           count(*) FILTER (WHERE es.cod_situacao = 1)      AS em_atividade,
           count(*) FILTER (WHERE es.localizacao = 'rural') AS rurais,
           count(*) FILTER (WHERE es.cod_dependencia = 1)   AS federais,
           count(*) FILTER (WHERE es.cod_dependencia = 2)   AS estaduais,
           count(*) FILTER (WHERE es.cod_dependencia = 3)   AS municipais,
           count(*) FILTER (WHERE es.cod_dependencia = 4)   AS privadas
    FROM escola es
    WHERE ST_Covers(m.geom, es.geom)
) e ON true
LEFT JOIN LATERAL (
    SELECT sum(ST_Length(ST_Intersection(t.geom, m.geom)::geography)) / 1000 AS km_rodovia,
           sum(ST_Length(ST_Intersection(t.geom, m.geom)::geography)) FILTER (
               WHERE t.cod_superficie IN ('PAV', 'DUP', 'EOD')) / 1000      AS km_pavimentada
    FROM trecho_rodoviario t
    WHERE ST_Intersects(t.geom, m.geom)
) r ON true;

COMMENT ON VIEW vw_indicadores_municipio IS
    'Indicadores por município com junção espacial (ST_Covers, ST_Intersection) e áreas/comprimentos em GEOGRAPHY. Base, seções 14.4 e 14.5.';
