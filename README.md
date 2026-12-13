# SBDG Escolas de Itabira

Sistema de banco de dados geográfico das escolas da Microrregião de Itabira (MG), com municípios, escolas e rodovias. Projeto prático de CSI803 – Banco de Dados Geográficos (UFOP).

## Problema

A Microrregião de Itabira tem 18 municípios e cerca de 620 escolas, muitas delas na zona rural. A secretaria de educação e os municípios precisam responder perguntas que dependem da localização: onde estão as escolas, quais ficam longe de uma rodovia pavimentada, quais atendem um bairro ou uma comunidade, como a oferta se distribui pela área e pela população de cada município e por onde passa cada rodovia. Uma planilha com o endereço das escolas não responde nenhuma delas. É o mesmo tipo de problema da alocação de alunos em escolas públicas por distância (Base de Conhecimento, seção 6.6).

O sistema guarda municípios, escolas e trechos rodoviários num banco geográfico, garante as regras espaciais na gravação e responde essas perguntas com consultas espaciais, exibindo tudo num mapa.

### Requisitos

Funcionais:
1. Exibir num mapa as escolas, as rodovias e os municípios, com legenda, filtros e os detalhes de cada elemento.
2. Cadastrar, alterar e excluir escolas e trechos rodoviários, desenhando a geometria no mapa.
3. Importar escolas e trechos de arquivos CSV ou GeoJSON, com limpeza e validação, antes de gravar.
4. Consultar:
   - as escolas a até X km de uma rodovia;
   - as N escolas mais próximas de um ponto e as escolas num raio;
   - as escolas longe de rodovia pavimentada;
   - as escolas contidas num município;
   - os municípios que uma rodovia atravessa;
   - os indicadores por município (escolas por área e por população, km de rodovia).
5. Mostrar o resultado de cada consulta no mapa.

Não funcionais:
1. Interface web própria; o usuário não acessa o banco pela linha de comando nem pelo SGBD.
2. Geometrias em SIRGAS 2000 (EPSG:4674); distâncias e áreas em metros.
3. Regras de integridade espaciais garantidas pelo próprio banco, valendo para qualquer gravação.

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

# 2. Aplicação em http://localhost:8080
./mvnw spring-boot:run
```

Na primeira vez, o Flyway cria as tabelas e a aplicação carrega sozinha os dados tratados de `db/seed/dados/tratados`: 18 municípios, 624 escolas e 148 trechos rodoviários. O log mostra "Carga inicial feita". Ninguém precisa usar o `psql` nem outra ferramenta do banco.

A carga (`CargaInicialService`) só roda com o banco sem municípios. Ela usa o `COPY` do PostgreSQL numa transação só, com todas as restrições ativas (R4, RT, R9): se uma linha falhar, nada é gravado. A pasta vem de `sbdg.carga.pasta`, no `application.yaml`, e a carga pode ser desligada com `sbdg.carga.automatica=false`. O `db/seed/carga.sql` continua disponível para quem quiser carregar pelo `psql`.

## Testes

`./mvnw test` não usa o banco do Docker Compose. Os testes sobem um PostGIS descartável com Testcontainers, a mesma imagem do `docker-compose.yml`. Por isso, basta o Docker estar aberto. As migrations do projeto rodam nesse banco junto com `src/test/resources/db/teste/V1000__dados_teste.sql`, que tem dados sintéticos: dois municípios quadrados, duas rodovias e quatro escolas em posições conhecidas.

| Classe | O que confere |
| --- | --- |
| `CargaInicialTest` | Carga inicial com os CSV reais num banco esvaziado (todas as restrições ativas), sem repetir a carga num banco com dados e sem gravar nada sem os arquivos |
| `RegrasEspaciaisTest` | Restrições RT (escola e trecho), R4 (municípios sobrepostos e vizinhos), R9 (`ck_trecho_simples`) e a extensão calculada em UTM 23S |
| `ImportacaoTest` | Linhas válidas, corrigidas e rejeitadas; números de linha do CSV; `crs` do GeoJSON; R9 na importação; efetivação feita uma vez só; descartar depois de gravar |
| `ConsultaTest` | As seis consultas comparadas com a posição conhecida dos dados ou com a força bruta, e a validação dos parâmetros |
| `ApiErrosTest` | Formato `{mensagem, erros}` para paginação inválida, domínio inexistente, parâmetro inválido e regra espacial violada (R9 volta 400 no campo `geom`) |
| `MapaTest` | Filtros das camadas, busca por nome sem acentos e sem curingas (no mapa e no cadastro), deslocamento sem mudar a geometria, simplificação sem perder trechos, recorte pela área visível, rodovia mais próxima e consulta de raio comparadas com a força bruta |

Para recomeçar do zero, `docker compose down -v` apaga o banco com todos os dados. Depois, repita os passos acima.

## Modelagem

Resumo do modelo OMT-G e do esquema físico (Base de Conhecimento, seções 7, 8, 10, 11 e 12). Os diagramas formais da entrega podem ser desenhados a partir daqui.

### Classes e representações

```mermaid
classDiagram
    direction LR
    class Municipio["Município «Polígono» · subdivisão planar"] {
        cod_ibge PK
        nome
        uf
        regiao_imediata
        area_km2
        populacao
    }
    class Escola["Escola «Ponto»"] {
        cod_inep PK
        nome
        dependencia
        situacao
        localizacao
        endereco, bairro, cep
    }
    class Trecho["Trecho rodoviário «Linha»"] {
        id_trecho PK
        codigo
        jurisdicao
        superficie
        extensao_km «derivada»
    }
    Escola "0..*" --> "1" Municipio : contido em (RT)
    Trecho "0..*" --> "1" Municipio : contido em (RT)
    Trecho "0..*" .. "0..*" Municipio : intercepta / cruza / toca (consulta)
```

| Classe | Representação (seções 5.4 e 6) | Por quê |
| --- | --- | --- |
| Município | Polígono (`MultiPolygon`); os 18 formam uma subdivisão planar da microrregião | Interessa o formato e a fronteira: contenção, área e agregação por região |
| Escola | Ponto (`Point`) | Só a localização interessa; a escola não tem dimensão na escala do projeto |
| Trecho rodoviário | Linha (`MultiLineString`), cortada no limite de cada município | Localização e comprimento. Não foi modelado como rede arco-nó (R6, R7) porque o sistema não calcula rotas |

As tabelas de domínio (dependência, situação, jurisdição e superfície) são classes convencionais, sem geometria.

### Restrições de integridade (seções 10 e 12)

| Tabela | Restrição | Onde é garantida |
| --- | --- | --- |
| `municipio` | R10/R11, polígono válido | `CHECK (ST_IsValid(geom))` (`ck_municipio_geom`) |
| `municipio` | R4, subdivisão planar: os municípios não se sobrepõem | Trigger `trg_r4_municipio_subdivisao` (V7), que rejeita o município que divide área com outro (`ST_Relate(a, b, '2********')`); vizinhos que só se tocam na divisa são aceitos. A cobertura total não é conferida, porque o banco não guarda o polígono da microrregião |
| `escola` | Ponto válido e não vazio | `ck_escola_geom` |
| `escola` | RT "contido em" município (o ponto pode estar na divisa) | Trigger `trg_rt_escola_municipio` com `ST_CoveredBy` (V4); o município é derivado da geometria |
| `trecho_rodoviario` | Linha válida e não vazia | `ck_trecho_geom` |
| `trecho_rodoviario` | R9, linha simples | `CHECK (ST_IsSimple(geom))` (`ck_trecho_simples`, V4) |
| `trecho_rodoviario` | RT "contido em" um único município, com 1 m de tolerância | Trigger `trg_rt_trecho_municipio` com `ST_CoveredBy` em UTM 23S (V4) |
| `trecho_rodoviario` | Extensão derivada da geometria | Trigger `trg_trecho_extensao` (V2), em UTM 23S |
| Todas | Typmod `geometry(Tipo, 4674)` e índice GiST | V1; os índices de expressão sobre `geom::geography` estão na V5 |

Pela API, uma violação de RT ou R9 volta como 400, com a mensagem no campo `geom`.

### Transformações (diagrama de transformação, seção 11.1)

Nenhuma classe derivada é materializada: todas são calculadas na consulta, como as classes de contorno tracejado do OMT-G.

| Entrada | Operação | Saída | Onde |
| --- | --- | --- | --- |
| Trecho | Seleção (superfície pavimentada: PAV, DUP, EOD) | Rodovia pavimentada | Consulta "longe de rodovia pavimentada" |
| Trecho | Buffer (raio em metros) | Faixa (polígono) | Consulta "perto de rodovias" |
| Ponto clicado | Buffer em `geography` | Círculo do raio | Consulta e ferramenta de raio |
| Município | Fusão (`ST_Union`) dos selecionados | Região unida | Consulta "indicadores" |
| Escola + Município | Agregação espacial (contagem por região) | Indicadores por município | View `vw_indicadores_municipio` (V5), não materializada |
| Trecho | Generalização cartográfica: simplificação conforme o zoom | Trecho generalizado | Camada de trechos do mapa |
| Escola + Trecho | Menor ligação (`ST_ShortestLine`) | Ligação até a rodovia | Detalhe da escola no mapa |

As apresentações estão em "Mapa interativo", abaixo.

### Sistema de referência

O banco guarda tudo em EPSG:4674 (SIRGAS 2000), o datum oficial do Brasil e o dos dados do IBGE (seções 14.2 e 15.4). Distâncias e áreas usam `geography` ou UTM 23S (EPSG:31983). A API devolve o GeoJSON em EPSG:4674, sem reprojetar para EPSG:4326 (WGS 84), embora a RFC 7946 e o esqueleto da seção 15.6 usem o WGS 84. A diferença entre os dois data é menor que 1 m, abaixo da precisão das coordenadas das escolas e invisível em qualquer zoom do mapa. Reprojetar a cada pedido custaria processamento sem mudar o desenho.

O esquema usado é o `public`. A seção 13.4 sugere um esquema próprio (`geodata`), mas o projeto já nasceu no `public` e a mudança não altera as consultas.

## Telas

Ficam em `src/main/resources/static`: mapa interativo (a tela inicial), escolas, trechos rodoviários, municípios, importação e consultas espaciais. Para incluir uma tela no menu, acrescente uma linha em `MENU`, no início de `js/comum.js`. A função `criarMapa`, no mesmo arquivo, devolve um mapa Leaflet já com os limites dos municípios; com `{ limites: false }`, só com o mapa de fundo. O `comum.js` também tem `formatar`, `escalaCores` (classes por quantis) e `conteudoPopup`, usados pelo mapa e pelas consultas. As telas precisam de internet para carregar o Leaflet e o mapa de fundo.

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
| `/api/consultas/raio` | GET | `lon`, `lat`, `raio` (km) e `dependencia` opcional |
| `/api/consultas/isoladas` | GET | `distancia` (km) e `rurais` (`true` ou `false`) |
| `/api/consultas/contencao` | GET | `municipio`, `predicado` (`coveredby`, `within` ou `contains`) e `dependencia` opcional |
| `/api/consultas/intersecao` | GET | `rodovia` e `predicado` (`intersects`, `crosses` ou `touches`) |
| `/api/consultas/indicadores` | GET | `municipios` opcional, códigos IBGE separados por vírgula, para a união |
| `/api/mapa/escolas` | GET | GeoJSON; filtros `municipio`, `dependencia`, `situacao`, `localizacao` e `nome`; traz `coincidentes` e `ordem_no_ponto` para o deslocamento |
| `/api/mapa/escolas/{codInep}/rodovia` | GET | Rodovia pavimentada mais próxima e a menor ligação até ela (`ST_ShortestLine`) |
| `/api/mapa/trechos` | GET | GeoJSON; filtros `superficie`, `jurisdicao` e `rodovia`; `zoom` define a simplificação e `area` (`oeste,sul,leste,norte`) o recorte |
| `/api/mapa/municipios` | GET | GeoJSON com os indicadores de `vw_indicadores_municipio` |

- O campo `geom` é GeoJSON, com coordenadas em longitude e latitude (EPSG:4674). Ver "Sistema de referência" em "Modelagem".
- O município de escolas e trechos é definido pela geometria. O trecho deve ficar inteiro em um único município, com 1 m de tolerância.
- A `extensaoKm` do trecho é calculada pelo banco.
- Os erros vêm como `{"mensagem": "...", "erros": {"campo": "..."}}`, inclusive os de `page` e `size`.
- As listagens paginadas aceitam no máximo 100 registros por página.

## Importação de dados

A tela de importação carrega escolas e trechos rodoviários a partir de um arquivo CSV ou GeoJSON. Os municípios são a base fixa da validação e entram só pela carga inicial, que a aplicação faz sozinha. O processo tem três passos:

1. **Carga:** o arquivo vai para uma área intermediária (`importacao_item`), sem tocar nas tabelas finais.
2. **Limpeza e validação**, feitas no PostGIS pela função `fn_tratar_importacao` (criada na V4; a versão em uso é a da V6, com as mensagens em português):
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

## Mapa interativo

`mapa.html` é a tela inicial. Ela separa a representação, que é a geometria guardada no banco, da apresentação, que é o desenho na tela (Base de Conhecimento, seção 5.3). O banco não muda; cada camada tem mais de uma apresentação, escolhida no painel, como num diagrama de apresentação do OMT-G (seção 11.2).

### Diagrama de apresentação

| Classe e apresentação | Simbologia e legenda | Detalhamento |
| --- | --- | --- |
| Escola (ponto) · Padrão · tela | Símbolo único | Círculo de 6 px, azul `#1f5fa8`, contorno branco |
| Escola · Por dependência | Federal, Estadual, Municipal, Privada | Roxo `#6a3d9a`, azul `#1f78b4`, verde `#33a02c`, laranja `#e6550d` |
| Escola · Por situação | Em atividade, Paralisada, Extinta | Verde `#2f8f46`, âmbar `#d08a12`, vermelho `#a92b2b` |
| Escola · Por localização | Urbana, Rural | Azul `#1f5fa8`, marrom `#b15928` |
| Trecho (linha) · Padrão | Traço único | Marrom `#7a4f05`, 2,5 px |
| Trecho · Por superfície | Duplicada, Pavimentada, Em obras, Implantada, Leito natural, Planejada, Não informada | Vermelho escuro de 5 px para a duplicada até cinza de 1,5 px; tracejado para obras, sem pavimento e planejada |
| Trecho · Por jurisdição | Federal, Estadual, Não informada | Vermelho 4 px, azul 3 px, cinza 2 px |
| Município (subdivisão planar) · Padrão | Limite municipal | Verde `#14624b`, 1,5 px, preenchimento quase transparente |
| Município · Coroplético | Escolas por 100 km², por 10 mil habitantes, número de escolas ou km de rodovia, em 5 faixas por quantis | Escala de cinza, como o exemplo "renda em escala de cinza" da seção 11.2, para não disputar com as cores das escolas |

A legenda mostra a contagem de cada classe. Clicar numa classe esconde ou mostra essa classe no mapa.

### Operações de apresentação (seção 11.2)

- **Atributos gráficos e classificação:** cor, tamanho, espessura e tracejado, conforme a tabela acima.
- **Deslocamento:** 164 escolas dividem só 34 coordenadas; num dos pontos, há 18 escolas. Elas são espalhadas em volta do ponto real, em anel ou em espiral, com uma linha até a coordenada verdadeira. O deslocamento é medido em pixels e refeito a cada zoom. A API só informa quantas escolas dividem o ponto, com uma função de janela (`count(*) OVER (PARTITION BY geom)`); a geometria não muda. O deslocamento pode ser desligado no painel.
- **Destaque e exagero:** o elemento selecionado cresce, ganha contorno e vem para a frente.

### Generalização cartográfica (seção 11.1)

Os trechos têm 89.448 vértices, ou 2,3 MB em GeoJSON. A API os simplifica com `ST_SimplifyPreserveTopology` em UTM 23S, com tolerância de meio pixel no zoom pedido. A partir do zoom 12, só vem a área visível, filtrada com `&&` sobre `ST_MakeEnvelope`, que usa o índice GiST. A partir do zoom 15, a geometria vem completa. A extensão mostrada continua sendo a do banco.

| Zoom | Tolerância | Vértices | Tamanho |
| --- | --- | --- | --- |
| 9 (região inteira) | 144 m | 1.245 | 74 KB |
| 11 | 36 m | 2.913 | 117 KB |
| 13 | 9 m | 6.336 | 205 KB |
| 15 | sem simplificar | 89.448 (só a área visível é pedida) | 2,3 MB para a região inteira |

### Detalhes, ferramentas e consultas

- **Detalhes:** clicar num elemento mostra todos os atributos no painel. A escola tem os botões "rodovia pavimentada mais próxima" (k-NN e `ST_ShortestLine`), "escolas num raio" e "mais próximas". O município mostra os indicadores (contagem por região) e as escolas contidas. O trecho mostra os municípios que a rodovia atravessa.
- **Ferramentas de clique:** escolas num raio a partir do ponto clicado (`ST_DWithin` com o círculo do buffer em `geography`) e as N mais próximas (k-NN).
- **Resultados das consultas:** a tela de consultas tem o botão "Abrir no mapa interativo". O resultado entra como camada própria, com anel preto em volta das escolas e legenda. O endereço `mapa.html#consulta=<rota>&<parâmetros>` reabre o mesmo resultado.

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
| João Victor Teixeira | [@joaov-teixeira](https://github.com/joaov-teixeira)|
| Márcio Paiva | [@marcio-paiva](https://github.com/marcio-paiva) |
| Pedro Barreto | [@pedronoman](https://github.com/pedronoman)|
