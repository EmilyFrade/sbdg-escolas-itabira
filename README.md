# SBDG Escolas de Itabira

Sistema de banco de dados geográfico das escolas da Microrregião de Itabira (MG), com municípios, escolas e rodovias. Projeto prático de CSI803 – Banco de Dados Geográficos (UFOP).

## Tecnologias

- Java 21 e Spring Boot
- PostgreSQL 16 com PostGIS 3.4, no Docker
- Flyway para as migrations e Hibernate Spatial para as geometrias
- HTML, JavaScript e Leaflet em `src/main/resources/static`

## Como rodar

É preciso ter o Java 21 e o Docker.

O banco usa a porta 5432. Se ela já estiver ocupada (por exemplo, por um PostgreSQL instalado na máquina), crie na raiz do projeto um arquivo `.env` com outra porta, antes do passo 1:

```
DB_PORT=5433
```

O Docker Compose e a aplicação leem esse arquivo.

```bash
# 1. Banco
docker compose up -d

# 2. Aplicação em http://localhost:8080 (o Flyway cria as tabelas)
./mvnw spring-boot:run

# 3. Dados de teste, em outro terminal, uma única vez e com as tabelas vazias
docker compose exec -w /seed db psql -U sbdg -d sbdg -f carga.sql
```

A carga deve trazer 18 municípios, 624 escolas e 148 trechos rodoviários. Para conferir:

```bash
docker compose exec db psql -U sbdg -d sbdg -c "SELECT (SELECT count(*) FROM municipio) AS municipios, (SELECT count(*) FROM escola) AS escolas, (SELECT count(*) FROM trecho_rodoviario) AS trechos"
```

## Testes

`./mvnw test` não usa o banco do Docker Compose. Os testes sobem um PostGIS descartável com Testcontainers, a mesma imagem do `docker-compose.yml`. Por isso, basta o Docker estar aberto. As migrations do projeto rodam nesse banco junto com `src/test/resources/db/teste/V1000__dados_teste.sql`, que tem dados sintéticos: dois municípios quadrados, duas rodovias e quatro escolas em posições conhecidas.

| Classe | O que confere |
| --- | --- |
| `RegrasEspaciaisTest` | Restrições RT (escola e trecho), R9 (`ck_trecho_simples`) e a extensão calculada em UTM 23S |
| `ImportacaoTest` | Linhas válidas, corrigidas e rejeitadas; números de linha do CSV; `crs` do GeoJSON; R9 na importação; efetivação feita uma vez só |
| `ConsultaTest` | As seis consultas comparadas com a posição conhecida dos dados ou com a força bruta, e a validação dos parâmetros |
| `ApiErrosTest` | Formato `{mensagem, erros}` para paginação inválida, domínio inexistente e parâmetro inválido |

Para recomeçar do zero, `docker compose down -v` apaga o banco com todos os dados. Depois, repita os passos acima.

## Telas

Ficam em `src/main/resources/static`: escolas, trechos rodoviários, municípios, importação e consultas espaciais. Para incluir uma tela no menu, acrescente uma linha em `MENU`, no início de `js/comum.js`. A função `criarMapa`, no mesmo arquivo, devolve um mapa Leaflet já com os limites dos municípios. As telas precisam de internet para carregar o Leaflet e o mapa de fundo.

## API

| Rota | Métodos | Observação |
| --- | --- | --- |
| `/api/escolas` | GET, POST | Filtros `nome` e `codIbge`; paginação com `page` e `size` |
| `/api/escolas/{codInep}` | GET, PUT, DELETE | |
| `/api/trechos` | GET, POST | Filtros `busca` (rodovia ou local) e `codIbge`; paginação com `page` e `size`; a listagem vem sem `geom` |
| `/api/trechos/{idTrecho}` | GET, PUT, DELETE | |
| `/api/municipios` | GET | Sem `geom` |
| `/api/municipios/limites` | GET | Todos os municípios com `geom`, para mapas |
| `/api/dominios/{lista}` | GET | `dependencias`, `situacoes`, `jurisdicoes` ou `superficies` |
| `/api/importacoes` | GET, POST | POST em `multipart/form-data`: `arquivo`, `camada` (`escola` ou `trecho`), `srid` e `fonte` |
| `/api/importacoes/{id}` | GET | Resumo da importação |
| `/api/importacoes/{id}/itens` | GET | Relatório por linha; filtro `situacao`; paginação com `page` e `size` |
| `/api/importacoes/{id}/geometrias` | GET | Geometrias tratadas, em GeoJSON |
| `/api/importacoes/{id}/efetivar` | POST | Grava as linhas aceitas |
| `/api/importacoes/{id}/descartar` | POST | Descarta a importação sem gravar nada |
| `/api/fontes` | GET | Metadados das fontes de cada camada |
| `/api/consultas/rodovias` | GET | Rodovias com código, número de trechos, km e superfícies |
| `/api/consultas/distancia-rodovia` | GET | `raio` (km), `rodovia` e `superficie` opcionais |
| `/api/consultas/proximas` | GET | `lon`, `lat`, `quantidade` (1 a 50) e `dependencia` opcional |
| `/api/consultas/isoladas` | GET | `distancia` (km) e `rurais` (`true` ou `false`) |
| `/api/consultas/contencao` | GET | `municipio`, `predicado` (`coveredby`, `within` ou `contains`) e `dependencia` opcional |
| `/api/consultas/intersecao` | GET | `rodovia` e `predicado` (`intersects`, `crosses` ou `touches`) |
| `/api/consultas/indicadores` | GET | `municipios` opcional, códigos IBGE separados por vírgula, para a união |

- O campo `geom` é GeoJSON, com coordenadas em longitude e latitude (EPSG:4674).
- O município de escolas e trechos é definido pela geometria. O trecho deve ficar inteiro em um único município, com 1 m de tolerância.
- A `extensaoKm` do trecho é calculada pelo banco.
- Os erros vêm como `{"mensagem": "...", "erros": {"campo": "..."}}`, inclusive os de `page` e `size`.
- As listagens paginadas aceitam no máximo 100 registros por página.

## Importação de dados

A tela de importação carrega escolas e trechos rodoviários a partir de um arquivo CSV ou GeoJSON. Os municípios são a base fixa da validação e entram só pela carga inicial. O processo tem três passos:

1. **Carga:** o arquivo vai para uma área intermediária (`importacao_item`), sem tocar nas tabelas finais.
2. **Limpeza e validação**, feitas no PostGIS pela função `fn_tratar_importacao` (migration V4):
   - lê a geometria em WKT, EWKT, GeoJSON ou latitude e longitude;
   - remove Z/M (`ST_Force2D`), reprojeta para EPSG:4674 (`ST_Transform`), corrige geometrias inválidas (`ST_MakeValid`) e remove vértices repetidos;
   - recusa trecho com autointerseção (R9) e geometria fora da microrregião ou, no caso do trecho, que não fique inteira num único município (RT "contido em");
   - confere campos obrigatórios, tamanhos, domínios, código INEP, CEP e chaves repetidas no arquivo.

   Cada linha sai como válida, corrigida (com a lista de correções) ou rejeitada (com os motivos), e a tela mostra o relatório e o mapa.
3. **Efetivação:** as linhas aceitas são gravadas. Uma chave já cadastrada (código INEP ou `id_trecho`) é atualizada, e as demais são inseridas.

A V4 também cria triggers para a restrição RT, que vale para qualquer gravação, inclusive as feitas direto no banco, e a restrição `ck_trecho_simples` (R9).

No GeoJSON, a tela já sugere o EPSG:4326, porque a RFC 7946 fixa o WGS 84. Um membro `crs` no arquivo (por exemplo, `urn:ogc:def:crs:EPSG::31983`) vale mais que o SRID escolhido. A V6 troca as mensagens internas do PostgreSQL por textos em português que dizem o que conferir no arquivo. No CSV, o número da linha é o da linha física do arquivo, mesmo quando um campo entre aspas tem quebra de linha.

Para testar, há arquivos com erros propositais em `db/seed/exemplos`. Os CSV de `db/seed/dados/tratados` também podem ser enviados pela tela: como os registros já existem, são atualizados.

## Consultas espaciais e índices

A tela de consultas tem seis consultas, cada uma com filtros, tabela ordenável, mapa e o SQL executado. A resposta da API traz:
- `resultado` e `referencia` em GeoJSON, montados pelo PostGIS (`ST_AsGeoJSON`);
- `colunas` e `resumo`;
- o `sql`, com os `parametros`.

| Tipo | Consulta | Funções PostGIS |
| --- | --- | --- |
| Distância | Escolas a até X km de uma rodovia, com a faixa (buffer) desenhada | `ST_DWithin` com `geography` |
| Distância | As N escolas mais próximas de um ponto clicado no mapa | k-NN com `<->` e `ST_Distance` |
| Distância | Escolas longe da rodovia pavimentada mais próxima | k-NN ponto × linha |
| Contenção | Escolas de um município e a distância de cada uma ao limite | `ST_CoveredBy`, `ST_Within` ou `ST_Contains` |
| Interseção | Municípios que uma rodovia intercepta, cruza ou toca, com os km em cada um | `ST_Intersects`, `ST_Crosses`, `ST_Touches`, `ST_Relate` (DE-9IM) e `ST_Intersection` |
| Agregação por área | Indicadores por município: escolas por dependência, escolas por 100 km² e por 10 mil habitantes, km de rodovia; união dos municípios selecionados | `COUNT`/`SUM` com junção espacial (`vw_indicadores_municipio`) e `ST_Union` |

Distâncias e áreas saem em metros, porque usam o cast para `geography`. A migration V5 cria índices GiST de expressão sobre `geom::geography`, já que o índice comum em `geom` não atende essa expressão. Comparação com `EXPLAIN ANALYZE`:

| Consulta | Sem o índice de expressão | Com o índice |
| --- | --- | --- |
| Escolas a até 2 km da BR-381 | Seq Scan em `trecho_rodoviario` para cada escola, 4,8 s | Index Scan `idx_trecho_geog`, 97 ms |
| 5 escolas mais próximas de um ponto | Seq Scan e ordenação das 625 escolas | Index Scan `idx_escola_geog` em ordem de distância (k-NN), 0,07 ms |

No vizinho mais próximo, o operador `<->` mede na esfera e o `ST_Distance` mede no esferoide. A diferença é de poucos metros, mas pode trocar a ordem de empates. Por isso, o índice traz alguns candidatos e a distância exata decide entre eles.

Os resultados foram conferidos contra cálculos independentes:
- força bruta sem índice: 79 escolas a até 2 km da BR-381 e 28 escolas rurais a mais de 5 km de rodovia pavimentada, os mesmos números da tela;
- distância em `geography` comparada com UTM 23S (EPSG:31983): diferença de até 1 m;
- área da união dos 18 municípios igual à soma das áreas, como esperado numa subdivisão planar.

Os trechos foram cortados no limite de cada município. Assim, uma rodovia que fica inteira dentro de um município, como a BR-120 ou a MG-436, intercepta esse município (`ST_Intersects`) mas não o cruza (`ST_Crosses`).

## Créditos dos dados

Dados de [github.com/marcio-paiva/base-geografica-educacao](https://github.com/marcio-paiva/base-geografica-educacao). Fontes originais:

- Municípios: IBGE (malha municipal e Censo 2022)
- Escolas: INEP (Censo Escolar 2025), via geobr/IPEA
- Rodovias: DNIT (SNV) e Semad/MG, via IDE-Sisema

## Integrantes

| Nome completo | GitHub |
| --- | --- |
| Emily Frade | [@emilyfrade](https://github.com/EmilyFrade) |
| Gustavo Rodrigues | [@gusparck](https://github.com/gusparck) |
 | João Victor Teixeira |  |
| Márcio Paiva | [@marcio-paiva](https://github.com/marcio-paiva) |
| Pedro Barreto | [@pedronoman](https://github.com/pedronoman)|
