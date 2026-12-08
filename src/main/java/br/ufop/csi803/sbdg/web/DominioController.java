package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.modelo.DominioDependencia;
import br.ufop.csi803.sbdg.modelo.DominioJurisdicao;
import br.ufop.csi803.sbdg.modelo.DominioSituacao;
import br.ufop.csi803.sbdg.modelo.DominioSuperficie;
import br.ufop.csi803.sbdg.repositorio.DominioDependenciaRepository;
import br.ufop.csi803.sbdg.repositorio.DominioJurisdicaoRepository;
import br.ufop.csi803.sbdg.repositorio.DominioSituacaoRepository;
import br.ufop.csi803.sbdg.repositorio.DominioSuperficieRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Listas fixas para os campos de seleção, no formato {"codigo", "descricao"}. */
@RestController
@RequestMapping("/api/dominios")
@RequiredArgsConstructor
public class DominioController {

    private final DominioDependenciaRepository dependencias;
    private final DominioSituacaoRepository situacoes;
    private final DominioJurisdicaoRepository jurisdicoes;
    private final DominioSuperficieRepository superficies;

    @GetMapping("/dependencias")
    List<DominioDependencia> dependencias() {
        return dependencias.findAll(Sort.by("codigo"));
    }

    @GetMapping("/situacoes")
    List<DominioSituacao> situacoes() {
        return situacoes.findAll(Sort.by("codigo"));
    }

    @GetMapping("/jurisdicoes")
    List<DominioJurisdicao> jurisdicoes() {
        return jurisdicoes.findAll(Sort.by("descricao"));
    }

    @GetMapping("/superficies")
    List<DominioSuperficie> superficies() {
        return superficies.findAll(Sort.by("descricao"));
    }
}
