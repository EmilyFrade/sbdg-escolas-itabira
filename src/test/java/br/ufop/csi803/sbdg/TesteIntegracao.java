package br.ufop.csi803.sbdg;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Base dos testes de integração: sobe a aplicação inteira contra um PostGIS no
 * Testcontainers, com as migrations do projeto e os dados sintéticos de
 * src/test/resources/db/teste. Todas as classes usam a mesma configuração, então o
 * Spring reaproveita o contexto e o container.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/teste")
@Import(TestcontainersConfiguration.class)
public abstract class TesteIntegracao {
}
