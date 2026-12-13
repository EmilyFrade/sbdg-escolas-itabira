package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.servico.ConsultaService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consultas espaciais. Os parâmetros chegam como texto e são validados no serviço,
 * para que cada erro aponte o campo do formulário.
 */
@RestController
@RequestMapping("/api/consultas")
@RequiredArgsConstructor
public class ConsultaController {

    private final ConsultaService servico;

    @GetMapping("/rodovias")
    List<Rodovia> rodovias() {
        return servico.rodovias();
    }

    @GetMapping("/distancia-rodovia")
    ConsultaResultado distanciaRodovia(
            @RequestParam(required = false) String rodovia,
            @RequestParam(required = false) String superficie,
            @RequestParam(required = false) String raio) {
        return servico.distanciaRodovia(rodovia, superficie, raio);
    }

    @GetMapping("/proximas")
    ConsultaResultado proximas(
            @RequestParam(required = false) String lon,
            @RequestParam(required = false) String lat,
            @RequestParam(required = false) String quantidade,
            @RequestParam(required = false) String dependencia) {
        return servico.proximas(lon, lat, quantidade, dependencia);
    }

    @GetMapping("/raio")
    ConsultaResultado raio(
            @RequestParam(required = false) String lon,
            @RequestParam(required = false) String lat,
            @RequestParam(required = false) String raio,
            @RequestParam(required = false) String dependencia) {
        return servico.raio(lon, lat, raio, dependencia);
    }

    @GetMapping("/isoladas")
    ConsultaResultado isoladas(
            @RequestParam(required = false) String distancia,
            @RequestParam(required = false) String rurais) {
        return servico.isoladas(distancia, rurais);
    }

    @GetMapping("/contencao")
    ConsultaResultado contencao(
            @RequestParam(required = false) String municipio,
            @RequestParam(required = false) String predicado,
            @RequestParam(required = false) String dependencia) {
        return servico.contencao(municipio, predicado, dependencia);
    }

    @GetMapping("/intersecao")
    ConsultaResultado intersecao(
            @RequestParam(required = false) String rodovia,
            @RequestParam(required = false) String predicado) {
        return servico.intersecao(rodovia, predicado);
    }

    @GetMapping("/indicadores")
    ConsultaResultado indicadores(@RequestParam(required = false) String municipios) {
        return servico.indicadores(municipios);
    }
}
