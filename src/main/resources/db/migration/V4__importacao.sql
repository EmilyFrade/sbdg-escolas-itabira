-- V4: importacao, limpeza e validacao dos dados (Integrante 3).
-- Referencias da Base de Conhecimento - BDG:
--   secao 10    restricoes de integridade espaciais (R9 linhas simples, R10 poligonos validos, RT "contido em")
--   secao 14.1  WKT/EWKT, SRID informado na insercao, ST_Force2D
--   secao 14.2  SRIDs: 4674 (SIRGAS 2000) para armazenar, 31983 (UTM 23S) para medir em metros
--   secao 14.5  ST_AsGeoJSON para exibir no mapa
--   secao 15.5  documentacao dos dados: fonte, SRID, data, escala, formato e tratamentos

-- ---------------------------------------------------------------------------
-- Metadados das fontes (checklist de dados, secao 15.5)
-- ---------------------------------------------------------------------------
CREATE TABLE fonte_dado (
    camada           varchar(10)   PRIMARY KEY,
    titulo           varchar(100)  NOT NULL,
    orgao            varchar(200)  NOT NULL,
    obtido_de        varchar(250)  NOT NULL,
    data_referencia  varchar(60)   NOT NULL,
    representacao    varchar(80)   NOT NULL,
    srid             integer       NOT NULL REFERENCES spatial_ref_sys (srid),
    escala           varchar(40)   NOT NULL,
    formato          varchar(80)   NOT NULL,
    metodo_captura   varchar(250)  NOT NULL,
    tratamentos      text          NOT NULL,
    CONSTRAINT ck_fonte_camada CHECK (camada IN ('municipio', 'escola', 'trecho'))
);
COMMENT ON TABLE fonte_dado IS 'Metadados de cada camada (Base de Conhecimento, secao 15.5).';

INSERT INTO fonte_dado VALUES
    ('municipio', 'Municípios da Microrregião de Itabira',
     'IBGE: Malha Municipal e Censo Demográfico 2022',
     'github.com/marcio-paiva/base-geografica-educacao', '2022',
     'Subdivisão planar (MultiPolygon)', 4674, '1:250.000', 'CSV com geometria em EWKT',
     'Malha territorial oficial do IBGE',
     'Recorte dos 18 municípios da microrregião de Itabira (IBGE 31031). Área e população do Censo 2022.'),
    ('escola', 'Escolas',
     'INEP: Censo Escolar 2025, via geobr (IPEA)',
     'github.com/marcio-paiva/base-geografica-educacao', 'Censo Escolar 2025',
     'Ponto (Point)', 4674, 'Não informada (coordenada pontual)', 'CSV com geometria em EWKT',
     'Coordenada do cadastro das escolas no INEP',
     'Filtro das escolas dos 18 municípios do recorte. Na importação: ponto dentro do município (RT).'),
    ('trecho', 'Trechos rodoviários',
     'DNIT (SNV) e Semad/MG, via IDE-Sisema',
     'github.com/marcio-paiva/base-geografica-educacao', 'Não informada na fonte',
     'Linha (MultiLineString)', 4674, 'Não informada', 'CSV com geometria em EWKT',
     'Base vetorial do Sistema Nacional de Viação e da rede estadual',
     'Rodovias cortadas pelo limite de cada município; extensão calculada em UTM 23S (EPSG:31983). '
     'Na importação: linha simples (R9) e contida em um único município (RT).');

-- ---------------------------------------------------------------------------
-- Importacoes: cada arquivo enviado fica numa area intermediaria (importacao_item)
-- ate ser efetivado. Assim a tela mostra o relatorio antes de gravar.
-- ---------------------------------------------------------------------------
CREATE TABLE importacao (
    id_importacao  integer       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    camada         varchar(10)   NOT NULL,
    arquivo        varchar(200)  NOT NULL,
    formato        varchar(10)   NOT NULL,
    fonte          varchar(200),
    srid_origem    integer       NOT NULL REFERENCES spatial_ref_sys (srid),
    situacao       varchar(12)   NOT NULL DEFAULT 'pendente',
    dt_envio       timestamptz   NOT NULL DEFAULT now(),
    dt_efetivacao  timestamptz,
    total          integer       NOT NULL DEFAULT 0,
    validas        integer       NOT NULL DEFAULT 0,
    corrigidas     integer       NOT NULL DEFAULT 0,
    rejeitadas     integer       NOT NULL DEFAULT 0,
    novas          integer       NOT NULL DEFAULT 0,
    existentes     integer       NOT NULL DEFAULT 0,
    CONSTRAINT ck_importacao_camada   CHECK (camada IN ('escola', 'trecho')),
    CONSTRAINT ck_importacao_formato  CHECK (formato IN ('csv', 'geojson')),
    CONSTRAINT ck_importacao_situacao CHECK (situacao IN ('pendente', 'efetivada', 'descartada'))
);

CREATE TABLE importacao_item (
    id_importacao   integer      NOT NULL REFERENCES importacao (id_importacao) ON DELETE CASCADE,
    linha           integer      NOT NULL,
    dados           jsonb        NOT NULL,          -- atributos como vieram no arquivo
    geom_texto      text,                           -- geometria como veio (EWKT, WKT ou GeoJSON)
    dados_tratados  jsonb,                          -- atributos depois da limpeza
    geom            geometry(Geometry, 4674),       -- geometria depois da limpeza
    cod_ibge        integer      REFERENCES municipio (cod_ibge),
    chave           bigint,                         -- cod_inep ou id_trecho
    situacao        varchar(10),
    acao            varchar(10),
    correcoes       text[]       NOT NULL DEFAULT '{}',
    erros           text[]       NOT NULL DEFAULT '{}',
    PRIMARY KEY (id_importacao, linha),
    CONSTRAINT ck_item_situacao CHECK (situacao IN ('valido', 'corrigido', 'rejeitado')),
    CONSTRAINT ck_item_acao     CHECK (acao IN ('inserir', 'atualizar'))
);
CREATE INDEX idx_importacao_item_geom ON importacao_item USING GIST (geom);

-- ---------------------------------------------------------------------------
-- Municipio que contem cada geometria (RT "contido em", secao 10.3/10.4).
-- Ponto: ST_CoveredBy, que aceita o ponto sobre a divisa.
-- Linha: inteira dentro de um municipio, com 1 m de tolerancia medida em UTM 23S.
-- ---------------------------------------------------------------------------
CREATE FUNCTION fn_municipio_do_ponto(p geometry) RETURNS integer AS $$
    SELECT m.cod_ibge FROM municipio m
    WHERE ST_CoveredBy(p, m.geom)
    ORDER BY m.cod_ibge
    LIMIT 1;
$$ LANGUAGE sql STABLE;

CREATE FUNCTION fn_municipio_da_linha(l geometry) RETURNS integer AS $$
    SELECT m.cod_ibge FROM municipio m
    WHERE ST_Intersects(m.geom, l)
      AND ST_CoveredBy(ST_Transform(l, 31983), ST_Buffer(ST_Transform(m.geom, 31983), 1))
    ORDER BY ST_Length(ST_Intersection(m.geom, l)) DESC
    LIMIT 1;
$$ LANGUAGE sql STABLE;

-- RT implementada como trigger (secao 10.4): vale para qualquer gravacao,
-- inclusive as feitas direto no banco, e nao so para as que passam pela aplicacao.
CREATE FUNCTION fn_rt_escola_municipio() RETURNS trigger AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM municipio m
                   WHERE m.cod_ibge = NEW.cod_ibge AND ST_CoveredBy(NEW.geom, m.geom)) THEN
        RAISE EXCEPTION 'A escola % não está dentro do município %.', NEW.cod_inep, NEW.cod_ibge
            USING ERRCODE = 'check_violation', CONSTRAINT = 'rt_escola_municipio';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_rt_escola_municipio
    BEFORE INSERT OR UPDATE OF geom, cod_ibge ON escola
    FOR EACH ROW EXECUTE FUNCTION fn_rt_escola_municipio();

CREATE FUNCTION fn_rt_trecho_municipio() RETURNS trigger AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM municipio m
                   WHERE m.cod_ibge = NEW.cod_ibge
                     AND ST_CoveredBy(ST_Transform(NEW.geom, 31983),
                                      ST_Buffer(ST_Transform(m.geom, 31983), 1))) THEN
        RAISE EXCEPTION 'O trecho % não está inteiro dentro do município %.', NEW.id_trecho, NEW.cod_ibge
            USING ERRCODE = 'check_violation', CONSTRAINT = 'rt_trecho_municipio';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_rt_trecho_municipio
    BEFORE INSERT OR UPDATE OF geom, cod_ibge ON trecho_rodoviario
    FOR EACH ROW EXECUTE FUNCTION fn_rt_trecho_municipio();

-- R9 (secao 10.2): o tracado do trecho deve ser uma linha simples, sem autointersecao.
ALTER TABLE trecho_rodoviario
    ADD CONSTRAINT ck_trecho_simples CHECK (ST_IsSimple(geom));

-- ---------------------------------------------------------------------------
-- Limpeza e validacao de uma importacao. Le cada linha, trata a geometria
-- (leitura, Force2D, Transform, MakeValid, tipo, R9, RT) e os atributos
-- (obrigatorios, tamanhos, dominios, duplicidade). Devolve o total de linhas.
-- ---------------------------------------------------------------------------
CREATE FUNCTION fn_texto(d jsonb, campo text) RETURNS text AS $$
    SELECT nullif(btrim(d ->> campo), '');
$$ LANGUAGE sql IMMUTABLE;

CREATE FUNCTION fn_tratar_importacao(p_id integer) RETURNS integer AS $$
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
BEGIN
    SELECT * INTO imp FROM importacao WHERE id_importacao = p_id FOR UPDATE;
    UPDATE importacao_item SET chave = NULL WHERE id_importacao = p_id;

    FOR it IN SELECT * FROM importacao_item WHERE id_importacao = p_id ORDER BY linha LOOP
        d := it.dados; t := '{}'; corr := '{}'; err := '{}'; g := NULL; cod := NULL; k := NULL;

        -- 1. Leitura da geometria (secao 14.1: WKT/EWKT; o SRID vem do EWKT ou do informado na tela)
        BEGIN
            IF it.geom_texto IS NOT NULL AND btrim(it.geom_texto) <> '' THEN
                IF left(btrim(it.geom_texto), 1) = '{' THEN
                    g := ST_SetSRID(ST_GeomFromGeoJSON(it.geom_texto), imp.srid_origem);
                ELSE
                    g := ST_GeomFromEWKT(it.geom_texto);
                    IF ST_SRID(g) = 0 THEN
                        g := ST_SetSRID(g, imp.srid_origem);
                    END IF;
                END IF;
            ELSIF fn_texto(d, 'longitude') IS NOT NULL AND fn_texto(d, 'latitude') IS NOT NULL THEN
                g := ST_SetSRID(ST_MakePoint(replace(fn_texto(d, 'longitude'), ',', '.')::float8,
                                             replace(fn_texto(d, 'latitude'), ',', '.')::float8),
                                imp.srid_origem);
            ELSE
                err := err || 'Geometria ausente.'::text;
            END IF;
        EXCEPTION WHEN OTHERS THEN
            err := err || ('Geometria ilegível: ' || SQLERRM);
            g := NULL;
        END;

        IF g IS NOT NULL AND ST_IsEmpty(g) THEN
            err := err || 'Geometria vazia.'::text;
            g := NULL;
        END IF;

        -- 2. Limpeza da geometria
        IF g IS NOT NULL THEN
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
                err := err || ('Não foi possível tratar a geometria: ' || SQLERRM);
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

-- ---------------------------------------------------------------------------
-- Efetivacao: trata de novo (os dados podem ter mudado desde a previa) e grava
-- as linhas aceitas, inserindo as novas e atualizando as existentes.
-- As triggers de extensao (V2) e de RT (acima) continuam valendo.
-- ---------------------------------------------------------------------------
CREATE FUNCTION fn_efetivar_importacao(p_id integer) RETURNS integer AS $$
DECLARE
    imp       importacao%ROWTYPE;
    max_id    integer;
    ultimo    bigint;
BEGIN
    SELECT * INTO imp FROM importacao WHERE id_importacao = p_id FOR UPDATE;
    IF imp.situacao <> 'pendente' THEN
        RAISE EXCEPTION 'A importação % já está %.', p_id, imp.situacao;
    END IF;
    PERFORM fn_tratar_importacao(p_id);

    IF imp.camada = 'escola' THEN
        INSERT INTO escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao,
                            localizacao, endereco, bairro, cep, geom)
        SELECT i.chave, t ->> 'nome', i.cod_ibge, (t ->> 'cod_dependencia')::smallint,
               (t ->> 'cod_situacao')::smallint, t ->> 'localizacao', t ->> 'endereco',
               t ->> 'bairro', t ->> 'cep', i.geom
        FROM importacao_item i, LATERAL (SELECT i.dados_tratados AS t) x
        WHERE i.id_importacao = p_id AND i.acao IS NOT NULL
        ORDER BY i.linha
        ON CONFLICT (cod_inep) DO UPDATE SET
            nome = EXCLUDED.nome, cod_ibge = EXCLUDED.cod_ibge,
            cod_dependencia = EXCLUDED.cod_dependencia, cod_situacao = EXCLUDED.cod_situacao,
            localizacao = EXCLUDED.localizacao, endereco = EXCLUDED.endereco,
            bairro = EXCLUDED.bairro, cep = EXCLUDED.cep, geom = EXCLUDED.geom,
            dt_atualizacao = now();
    ELSE
        -- Linhas com identificador: insere ou atualiza o trecho com esse id
        INSERT INTO trecho_rodoviario (id_trecho, cod_ibge, codigo, codigo_snv, tipo_trecho,
                                       local_inicial, local_final, cod_jurisdicao, cod_superficie,
                                       extensao_km, geom)
        OVERRIDING SYSTEM VALUE
        SELECT i.chave::integer, i.cod_ibge, t ->> 'codigo', t ->> 'codigo_snv', t ->> 'tipo_trecho',
               t ->> 'local_inicial', t ->> 'local_final', t ->> 'cod_jurisdicao', t ->> 'cod_superficie',
               (t ->> 'extensao_km')::numeric, i.geom
        FROM importacao_item i, LATERAL (SELECT i.dados_tratados AS t) x
        WHERE i.id_importacao = p_id AND i.acao IS NOT NULL AND i.chave IS NOT NULL
        ORDER BY i.linha
        ON CONFLICT (id_trecho) DO UPDATE SET
            cod_ibge = EXCLUDED.cod_ibge, codigo = EXCLUDED.codigo, codigo_snv = EXCLUDED.codigo_snv,
            tipo_trecho = EXCLUDED.tipo_trecho, local_inicial = EXCLUDED.local_inicial,
            local_final = EXCLUDED.local_final, cod_jurisdicao = EXCLUDED.cod_jurisdicao,
            cod_superficie = EXCLUDED.cod_superficie, geom = EXCLUDED.geom;

        -- Linhas sem identificador: o banco gera o id
        INSERT INTO trecho_rodoviario (cod_ibge, codigo, codigo_snv, tipo_trecho, local_inicial,
                                       local_final, cod_jurisdicao, cod_superficie, extensao_km, geom)
        SELECT i.cod_ibge, t ->> 'codigo', t ->> 'codigo_snv', t ->> 'tipo_trecho', t ->> 'local_inicial',
               t ->> 'local_final', t ->> 'cod_jurisdicao', t ->> 'cod_superficie',
               (t ->> 'extensao_km')::numeric, i.geom
        FROM importacao_item i, LATERAL (SELECT i.dados_tratados AS t) x
        WHERE i.id_importacao = p_id AND i.acao IS NOT NULL AND i.chave IS NULL
        ORDER BY i.linha;

        -- Ids informados acima da sequence nao podem colidir com os proximos cadastros
        SELECT max(id_trecho) INTO max_id FROM trecho_rodoviario;
        SELECT coalesce(last_value, 999) INTO ultimo FROM pg_sequences
        WHERE schemaname = current_schema() AND sequencename = 'trecho_rodoviario_id_trecho_seq';
        IF max_id > ultimo THEN
            PERFORM setval(pg_get_serial_sequence('trecho_rodoviario', 'id_trecho'), max_id);
        END IF;
    END IF;

    UPDATE importacao SET situacao = 'efetivada', dt_efetivacao = now() WHERE id_importacao = p_id;
    RETURN (SELECT novas + existentes FROM importacao WHERE id_importacao = p_id);
END;
$$ LANGUAGE plpgsql;
