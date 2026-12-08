# SBDG Escolas de Itabira

Sistema de banco de dados geográfico das escolas da Microrregião de Itabira (MG), com municípios, escolas e rodovias. Projeto prático de CSI803 – Banco de Dados Geográficos (UFOP).

## Integrantes

| Parte | Integrante |
| --- | --- |
| Cadastro dos dados | Emily Frade |
| Importação e tratamento | _a preencher_ |
| Consultas e análises espaciais | _a preencher_ |
| Mapa interativo | _a preencher_ |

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

## Créditos dos dados

Dados de [github.com/marcio-paiva/base-geografica-educacao](https://github.com/marcio-paiva/base-geografica-educacao). Fontes originais:

- Municípios: IBGE (malha municipal e Censo 2022)
- Escolas: INEP (Censo Escolar 2025), via geobr/IPEA
- Rodovias: DNIT (SNV) e Semad/MG, via IDE-Sisema
