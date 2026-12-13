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

`./mvnw test` usa o mesmo banco, que precisa estar no ar.

Para recomeçar do zero, `docker compose down -v` apaga o banco com todos os dados. Depois, repita os passos acima.

## Telas

Ficam em `src/main/resources/static`: escolas, trechos rodoviários, municípios e importação. Para incluir uma tela no menu, acrescente uma linha em `MENU`, no início de `js/comum.js`. A função `criarMapa`, no mesmo arquivo, devolve um mapa Leaflet já com os limites dos municípios. As telas precisam de internet para carregar o Leaflet e o mapa de fundo.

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

- O campo `geom` é GeoJSON, com coordenadas em longitude e latitude (EPSG:4674).
- O município de escolas e trechos é definido pela geometria. O trecho deve ficar inteiro em um único município, com 1 m de tolerância.
- A `extensaoKm` do trecho é calculada pelo banco.
- Os erros vêm como `{"mensagem": "...", "erros": {"campo": "..."}}`.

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

Para testar, há arquivos com erros propositais em `db/seed/exemplos`. Os CSV de `db/seed/dados/tratados` também podem ser enviados pela tela: como os registros já existem, são atualizados.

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
