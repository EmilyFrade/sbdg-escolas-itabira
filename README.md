# SBDG Escolas de Itabira

Sistema de banco de dados geográfico das escolas da Microrregião de Itabira (MG), com municípios, escolas e rodovias. Projeto prático de CSI803 – Banco de Dados Geográficos (UFOP).

## Tecnologias

- Java 21 e Spring Boot
- PostgreSQL 16 com PostGIS 3.4, no Docker
- Flyway para as migrations e Hibernate Spatial para as geometrias
- HTML, JavaScript e Leaflet em `src/main/resources/static`

## Como rodar

É preciso ter o Java 21 e o Docker. A porta 5432 precisa estar livre.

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

Ficam em `src/main/resources/static`: escolas, trechos rodoviários e municípios. Para incluir uma tela no menu, acrescente uma linha em `MENU`, no início de `js/comum.js`. A função `criarMapa`, no mesmo arquivo, devolve um mapa Leaflet já com os limites dos municípios. As telas precisam de internet para carregar o Leaflet e o mapa de fundo.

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

- O campo `geom` é GeoJSON, com coordenadas em longitude e latitude (EPSG:4674).
- O município de escolas e trechos é definido pela geometria. O trecho deve ficar inteiro em um único município, com 1 m de tolerância.
- A `extensaoKm` do trecho é calculada pelo banco.
- Os erros vêm como `{"mensagem": "...", "erros": {"campo": "..."}}`.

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
