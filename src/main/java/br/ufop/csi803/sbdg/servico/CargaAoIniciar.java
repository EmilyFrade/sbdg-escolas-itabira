package br.ufop.csi803.sbdg.servico;

import java.nio.file.Path;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Ao subir a aplicação, depois das migrations do Flyway, faz a carga inicial se o banco
 * estiver vazio. A pasta vem de sbdg.carga.pasta (relativa à raiz do projeto) e a carga
 * pode ser desligada com sbdg.carga.automatica=false.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class CargaAoIniciar implements ApplicationRunner {

    private final CargaInicialService carga;

    @Value("${sbdg.carga.automatica:true}")
    private boolean automatica;

    @Value("${sbdg.carga.pasta:db/seed/dados/tratados}")
    private Path pasta;

    @Override
    public void run(ApplicationArguments argumentos) {
        if (!automatica) {
            return;
        }
        Map<String, Long> gravadas = carga.carregarSeVazio(pasta);
        if (!gravadas.isEmpty()) {
            log.info("Carga inicial feita a partir de {}: {}", pasta.toAbsolutePath(), gravadas);
        }
    }
}
