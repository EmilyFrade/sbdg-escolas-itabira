package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.modelo.Municipio;
import br.ufop.csi803.sbdg.repositorio.MunicipioRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Só consulta: os municípios vêm prontos do IBGE. */
@RestController
@RequestMapping("/api/municipios")
@RequiredArgsConstructor
public class MunicipioController {

    private final MunicipioRepository municipios;

    @GetMapping
    List<MunicipioResumo> listar() {
        return municipios.listar();
    }

    /** Todos os municípios com a geometria, para desenhar os limites nos mapas. */
    @GetMapping("/limites")
    List<Municipio> listarComLimites() {
        return municipios.findAll(Sort.by("nome"));
    }
}
