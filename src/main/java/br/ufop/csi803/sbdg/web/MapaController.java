package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.servico.MapaService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Camadas do mapa interativo em GeoJSON (Integrante 5). Os parâmetros são validados no serviço. */
@RestController
@RequestMapping("/api/mapa")
@RequiredArgsConstructor
public class MapaController {

    private final MapaService servico;

    @GetMapping("/escolas")
    JsonNode escolas(
            @RequestParam(required = false) String municipio,
            @RequestParam(required = false) String dependencia,
            @RequestParam(required = false) String situacao,
            @RequestParam(required = false) String localizacao,
            @RequestParam(required = false) String nome) {
        return servico.escolas(municipio, dependencia, situacao, localizacao, nome);
    }

    @GetMapping("/trechos")
    JsonNode trechos(
            @RequestParam(required = false) String superficie,
            @RequestParam(required = false) String jurisdicao,
            @RequestParam(required = false) String rodovia,
            @RequestParam(required = false) String zoom,
            @RequestParam(required = false) String area) {
        return servico.trechos(superficie, jurisdicao, rodovia, zoom, area);
    }

    @GetMapping("/escolas/{codInep}/rodovia")
    JsonNode rodoviaMaisProxima(@PathVariable String codInep) {
        return servico.rodoviaMaisProxima(codInep);
    }

    @GetMapping("/municipios")
    JsonNode municipios() {
        return servico.municipios();
    }
}
