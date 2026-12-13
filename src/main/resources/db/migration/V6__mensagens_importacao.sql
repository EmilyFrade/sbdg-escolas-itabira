-- V6: correções da revisão de 13/12 (Integrante 3).
-- As rejeições por geometria ilegível ou não reprojetável repetiam a mensagem
-- interna do PostgreSQL (SQLERRM), técnica e em inglês. A função de tratamento é
-- redefinida com mensagens em português que dizem o que conferir no arquivo.
-- O resto da função é igual ao da V4 (Base de Conhecimento, seções 10, 14.1 e 14.2).

CREATE OR REPLACE FUNCTION fn_tratar_importacao(p_id integer) RETURNS integer AS $$
DECLARE
    imp    importacao%ROWTYPE;
    it     importacao_item%ROWTYPE;
    g      geometry;
    d      jsonb;
    t      jsonb;
    corr   text[];
    err    text[];
    v      text;
    v2     text;
    cod    integer;
    k      bigint;
    n      integer;
    ext    numeric;
    linha_dup integer;
    leitura text;   -- formato que estava sendo lido, para a mensagem de erro
    srid_lido integer;
BEGIN
    SELECT * INTO imp FROM importacao WHERE id_importacao = p_id FOR UPDATE;
    UPDATE importacao_item SET chave = NULL WHERE id_importacao = p_id;

    FOR it IN SELECT * FROM importacao_item WHERE id_importacao = p_id ORDER BY linha LOOP
        d := it.dados; t := '{}'; corr := '{}'; err := '{}'; g := NULL; cod := NULL; k := NULL; leitura := NULL;

        -- 1. Leitura da geometria (secao 14.1: WKT/EWKT; o SRID vem do EWKT ou do informado na tela)
        BEGIN
            IF it.geom_texto IS NOT NULL AND btrim(it.geom_texto) <> '' THEN
                IF left(btrim(it.geom_texto), 1) = '{' THEN
                    leitura := 'geojson';
                    g := ST_SetSRID(ST_GeomFromGeoJSON(it.geom_texto), imp.srid_origem);
                ELSE
                    leitura := 'wkt';
                    g := ST_GeomFromEWKT(it.geom_texto);
                    IF ST_SRID(g) = 0 THEN
                        g := ST_SetSRID(g, imp.srid_origem);
                    END IF;
                END IF;
            ELSIF fn_texto(d, 'longitude') IS NOT NULL AND fn_texto(d, 'latitude') IS NOT NULL THEN
                leitura := 'latlon';
                g := ST_SetSRID(ST_MakePoint(replace(fn_texto(d, 'longitude'), ',', '.')::float8,
                                             replace(fn_texto(d, 'latitude'), ',', '.')::float8),
                                imp.srid_origem);
            ELSE
                err := err || 'Geometria ausente.'::text;
            END IF;
        EXCEPTION WHEN OTHERS THEN
            err := err || CASE leitura
                WHEN 'geojson' THEN 'Geometria ilegível: o GeoJSON não descreve uma geometria válida (confira o tipo e as coordenadas).'
                WHEN 'latlon'  THEN format('Latitude ("%s") ou longitude ("%s") não é um número.',
                                           fn_texto(d, 'latitude'), fn_texto(d, 'longitude'))
                ELSE 'Geometria ilegível: o texto não está em WKT nem em EWKT.' END;
            g := NULL;
        END;

        IF g IS NOT NULL AND ST_IsEmpty(g) THEN
            err := err || 'Geometria vazia.'::text;
            g := NULL;
        END IF;

        -- 2. Limpeza da geometria
        IF g IS NOT NULL THEN
            srid_lido := ST_SRID(g);
            BEGIN
                IF ST_CoordDim(g) > 2 THEN
                    g := ST_Force2D(g);
                    corr := corr || 'Coordenadas Z/M removidas (ST_Force2D).'::text;
                END IF;
                IF ST_SRID(g) <> 4674 THEN
                    corr := corr || format('Reprojetada de EPSG:%s para EPSG:4674 (ST_Transform).', ST_SRID(g));
                    g := ST_Transform(g, 4674);
                END IF;
                IF NOT ST_IsValid(g) THEN
                    corr := corr || format('Geometria inválida corrigida com ST_MakeValid (%s).', ST_IsValidReason(g));
                    g := ST_MakeValid(g);
                END IF;
            EXCEPTION WHEN OTHERS THEN
                err := err || CASE WHEN ST_SRID(g) <> 4674 THEN
                    format('Não foi possível reprojetar de EPSG:%s para EPSG:4674: SRID desconhecido ou coordenadas fora desse sistema.', srid_lido)
                    ELSE 'Não foi possível corrigir a geometria.' END;
                g := NULL;
            END;
        END IF;

        IF imp.camada = 'escola' THEN
            -- 3a. Geometria da escola: ponto (secao 5.4) dentro de um municipio (RT)
            IF g IS NOT NULL THEN
                IF GeometryType(g) = 'MULTIPOINT' AND ST_NumGeometries(g) = 1 THEN
                    g := ST_GeometryN(g, 1);
                    corr := corr || 'MultiPoint com um único ponto convertido para Point.'::text;
                END IF;
                IF GeometryType(g) <> 'POINT' THEN
                    err := err || format('A escola deve ser um ponto, mas veio %s.', GeometryType(g));
                ELSE
                    cod := fn_municipio_do_ponto(g);
                    IF cod IS NULL THEN
                        err := err || 'O ponto está fora dos municípios da microrregião (RT "contido em").'::text;
                    END IF;
                END IF;
            END IF;

            -- 4a. Atributos da escola (mesmas regras do cadastro)
            v := fn_texto(d, 'cod_inep');
            IF v IS NULL THEN
                err := err || 'Código INEP ausente.'::text;
            ELSIF v !~ '^[0-9]{8}$' THEN
                err := err || format('Código INEP "%s" deve ter 8 dígitos.', v);
            ELSE
                k := v::bigint;
                t := t || jsonb_build_object('cod_inep', k);
            END IF;

            v := fn_texto(d, 'nome');
            IF v IS NULL THEN
                err := err || 'Nome ausente.'::text;
            ELSIF length(v) > 150 THEN
                err := err || 'Nome com mais de 150 caracteres.'::text;
            ELSE
                t := t || jsonb_build_object('nome', v);
            END IF;

            v := fn_texto(d, 'cod_dependencia');
            IF v IS NULL THEN
                err := err || 'Dependência administrativa ausente.'::text;
            ELSIF v !~ '^[0-9]{1,4}$' OR NOT EXISTS (SELECT 1 FROM dominio_dependencia WHERE cod_dependencia = v::smallint) THEN
                err := err || format('Dependência "%s" não existe no domínio.', v);
            ELSE
                t := t || jsonb_build_object('cod_dependencia', v::smallint);
            END IF;

            v := fn_texto(d, 'cod_situacao');
            IF v IS NULL THEN
                err := err || 'Situação ausente.'::text;
            ELSIF v !~ '^[0-9]{1,4}$' OR NOT EXISTS (SELECT 1 FROM dominio_situacao WHERE cod_situacao = v::smallint) THEN
                err := err || format('Situação "%s" não existe no domínio.', v);
            ELSE
                t := t || jsonb_build_object('cod_situacao', v::smallint);
            END IF;

            v := fn_texto(d, 'localizacao');
            IF v IS NULL THEN
                err := err || 'Localização ausente.'::text;
            ELSIF lower(v) NOT IN ('urbana', 'rural') THEN
                err := err || format('Localização "%s" deve ser urbana ou rural.', v);
            ELSE
                IF v <> lower(v) THEN
                    corr := corr || format('Localização "%s" padronizada para "%s".', v, lower(v));
                END IF;
                t := t || jsonb_build_object('localizacao', lower(v));
            END IF;

            v := fn_texto(d, 'endereco');
            IF v IS NULL THEN
                err := err || 'Endereço ausente.'::text;
            ELSIF length(v) > 200 THEN
                err := err || 'Endereço com mais de 200 caracteres.'::text;
            ELSE
                t := t || jsonb_build_object('endereco', v);
            END IF;

            v := fn_texto(d, 'bairro');
            IF length(v) > 100 THEN
                err := err || 'Bairro com mais de 100 caracteres.'::text;
            ELSIF v IS NOT NULL THEN
                t := t || jsonb_build_object('bairro', v);
            END IF;

            v := fn_texto(d, 'cep');
            IF v IS NOT NULL THEN
                v2 := regexp_replace(v, '[^0-9]', '', 'g');
                IF v2 !~ '^[0-9]{8}$' THEN
                    err := err || format('CEP "%s" deve ter 8 dígitos.', v);
                ELSE
                    IF v2 <> v THEN
                        corr := corr || format('CEP "%s" gravado sem pontuação.', v);
                    END IF;
                    t := t || jsonb_build_object('cep', v2);
                END IF;
            END IF;

            v := fn_texto(d, 'cod_ibge');
            IF v IS NOT NULL AND cod IS NOT NULL AND v <> cod::text THEN
                corr := corr || format('Município informado (%s) substituído por %s, o que contém o ponto.', v, cod);
            END IF;

        ELSE
            -- 3b. Geometria do trecho: linha simples (R9) inteira em um municipio (RT)
            IF g IS NOT NULL THEN
                IF GeometryType(g) = 'GEOMETRYCOLLECTION' THEN
                    g := ST_CollectionExtract(g, 2);
                END IF;
                -- LineString vira MultiLineString sem perda; por isso nao conta como correcao
                IF GeometryType(g) = 'LINESTRING' THEN
                    g := ST_Multi(g);
                END IF;
                IF GeometryType(g) <> 'MULTILINESTRING' OR ST_IsEmpty(g) THEN
                    err := err || format('O trecho deve ser uma linha, mas veio %s.', GeometryType(g));
                ELSE
                    n := ST_NPoints(g);
                    g := ST_RemoveRepeatedPoints(g);
                    IF ST_NPoints(g) <> n THEN
                        corr := corr || format('%s vértice(s) repetido(s) removido(s) (ST_RemoveRepeatedPoints).', n - ST_NPoints(g));
                    END IF;
                    IF NOT ST_IsSimple(g) THEN
                        err := err || 'O traçado tem autointerseção (R9: a linha deve ser simples).'::text;
                    END IF;
                    ext := round((ST_Length(ST_Transform(g, 31983)) / 1000)::numeric, 3);
                    IF ext = 0 THEN
                        err := err || 'O traçado é curto demais (menos de 1 m).'::text;
                    END IF;
                    t := t || jsonb_build_object('extensao_km', ext);
                    v := replace(fn_texto(d, 'extensao_km'), ',', '.');
                    IF v ~ '^[0-9]+(\.[0-9]+)?$' AND v::numeric <> ext THEN
                        corr := corr || format('Extensão informada (%s km) substituída pela calculada em UTM 23S (%s km).', v, ext);
                    END IF;
                    cod := fn_municipio_da_linha(g);
                    IF cod IS NULL THEN
                        err := err || 'O traçado não fica inteiro dentro de um único município (RT "contido em", 1 m de tolerância).'::text;
                    END IF;
                END IF;
            END IF;

            -- 4b. Atributos do trecho
            v := fn_texto(d, 'id_trecho');
            IF v IS NOT NULL THEN
                IF v !~ '^[0-9]{1,9}$' OR v::bigint = 0 THEN
                    err := err || format('Identificador do trecho "%s" deve ser um número positivo.', v);
                ELSE
                    k := v::bigint;
                    t := t || jsonb_build_object('id_trecho', k);
                END IF;
            END IF;

            FOREACH v2 IN ARRAY ARRAY['codigo:10', 'codigo_snv:15', 'tipo_trecho:20', 'local_inicial:100', 'local_final:100'] LOOP
                v := fn_texto(d, split_part(v2, ':', 1));
                IF length(v) > split_part(v2, ':', 2)::integer THEN
                    err := err || format('Campo %s com mais de %s caracteres.', split_part(v2, ':', 1), split_part(v2, ':', 2));
                ELSIF v IS NOT NULL THEN
                    t := t || jsonb_build_object(split_part(v2, ':', 1), v);
                END IF;
            END LOOP;

            v := fn_texto(d, 'cod_jurisdicao');
            IF v IS NULL THEN
                err := err || 'Jurisdição ausente.'::text;
            ELSIF NOT EXISTS (SELECT 1 FROM dominio_jurisdicao WHERE cod_jurisdicao = upper(v)) THEN
                err := err || format('Jurisdição "%s" não existe no domínio.', v);
            ELSE
                IF v <> upper(v) THEN
                    corr := corr || format('Jurisdição "%s" padronizada para "%s".', v, upper(v));
                END IF;
                t := t || jsonb_build_object('cod_jurisdicao', upper(v));
            END IF;

            v := fn_texto(d, 'cod_superficie');
            IF v IS NULL THEN
                err := err || 'Superfície ausente.'::text;
            ELSIF NOT EXISTS (SELECT 1 FROM dominio_superficie WHERE cod_superficie = upper(v)) THEN
                err := err || format('Superfície "%s" não existe no domínio.', v);
            ELSE
                IF v <> upper(v) THEN
                    corr := corr || format('Superfície "%s" padronizada para "%s".', v, upper(v));
                END IF;
                t := t || jsonb_build_object('cod_superficie', upper(v));
            END IF;
        END IF;

        -- 5. Duplicidade no proprio arquivo
        IF k IS NOT NULL THEN
            SELECT min(linha) INTO linha_dup FROM importacao_item
            WHERE id_importacao = p_id AND linha < it.linha AND chave = k;
            IF linha_dup IS NOT NULL THEN
                err := err || format('Chave %s repetida no arquivo (já aparece na linha %s).', k, linha_dup);
            END IF;
        END IF;

        IF cod IS NOT NULL THEN
            t := t || jsonb_build_object('cod_ibge', cod);
        END IF;

        UPDATE importacao_item SET
            geom = CASE WHEN ST_SRID(g) = 4674 THEN g END,
            dados_tratados = t,
            cod_ibge = cod,
            chave = k,
            correcoes = corr,
            erros = err,
            situacao = CASE WHEN cardinality(err) > 0 THEN 'rejeitado'
                            WHEN cardinality(corr) > 0 THEN 'corrigido'
                            ELSE 'valido' END,
            acao = CASE
                WHEN cardinality(err) > 0 THEN NULL
                WHEN imp.camada = 'escola' AND EXISTS (SELECT 1 FROM escola WHERE cod_inep = k) THEN 'atualizar'
                WHEN imp.camada = 'trecho' AND EXISTS (SELECT 1 FROM trecho_rodoviario WHERE id_trecho = k) THEN 'atualizar'
                ELSE 'inserir' END
        WHERE id_importacao = p_id AND linha = it.linha;
    END LOOP;

    UPDATE importacao i SET
        total      = s.total,
        validas    = s.validas,
        corrigidas = s.corrigidas,
        rejeitadas = s.rejeitadas,
        novas      = s.novas,
        existentes = s.existentes
    FROM (SELECT count(*) AS total,
                 count(*) FILTER (WHERE situacao = 'valido')    AS validas,
                 count(*) FILTER (WHERE situacao = 'corrigido') AS corrigidas,
                 count(*) FILTER (WHERE situacao = 'rejeitado') AS rejeitadas,
                 count(*) FILTER (WHERE acao = 'inserir')       AS novas,
                 count(*) FILTER (WHERE acao = 'atualizar')     AS existentes
          FROM importacao_item WHERE id_importacao = p_id) s
    WHERE i.id_importacao = p_id;

    RETURN (SELECT total FROM importacao WHERE id_importacao = p_id);
END;
$$ LANGUAGE plpgsql;
