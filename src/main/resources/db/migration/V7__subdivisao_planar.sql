-- V7: restrição R4 (subdivisão planar) nos municípios.
-- Referências: Base de Conhecimento, seção 10.2 (R4: "polígonos que não se interceptam,
-- não se sobrepõem e cobrem todo o espaço") e seção 10.4 (ponte para o PostGIS:
-- "R4 (subdivisão planar) → trigger que rejeita ST_Overlaps / ST_Intersects entre
-- interiores (ST_Relate(a,b,'2********')) com outros polígonos da tabela").
--
-- A matriz '2********' (DE-9IM, seção 9.3) exige que a interseção dos interiores tenha
-- dimensão 2, ou seja, que os dois polígonos dividam área. Municípios vizinhos, que só
-- se tocam na divisa (interseção de dimensão 1), continuam permitidos.
--
-- A cobertura total (a outra metade da R4) não é conferida: o sistema não guarda o
-- polígono da microrregião, então não há um "todo" contra o qual comparar. Os 18
-- municípios da carga formam a microrregião inteira (área da união = soma das áreas).

CREATE FUNCTION fn_r4_municipio_subdivisao() RETURNS trigger AS $$
DECLARE
    vizinho text;
BEGIN
    SELECT m.nome INTO vizinho
    FROM municipio m
    WHERE m.cod_ibge <> NEW.cod_ibge
      AND m.geom && NEW.geom                      -- filtro pelo índice GiST idx_municipio_geom
      AND ST_Relate(m.geom, NEW.geom, '2********')
    LIMIT 1;
    IF vizinho IS NOT NULL THEN
        RAISE EXCEPTION 'O município % se sobrepõe a %: numa subdivisão planar os polígonos não podem dividir área (R4).',
                NEW.nome, vizinho
            USING ERRCODE = 'check_violation', CONSTRAINT = 'r4_municipio_subdivisao';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_r4_municipio_subdivisao
    BEFORE INSERT OR UPDATE OF geom ON municipio
    FOR EACH ROW EXECUTE FUNCTION fn_r4_municipio_subdivisao();
