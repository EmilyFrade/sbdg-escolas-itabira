package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.servico.TrechoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trechos")
@RequiredArgsConstructor
public class TrechoController {

    private final TrechoService servico;

    @GetMapping
    PagedModel<TrechoResumo> listar(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) Integer codIbge,
            @RequestParam(defaultValue = "0") @PositiveOrZero(message = "A página não pode ser negativa.") int page,
            @RequestParam(defaultValue = "20") @Positive(message = "Use pelo menos 1 registro por página.")
            @Max(value = 100, message = "Use no máximo 100 registros por página.") int size) {
        return new PagedModel<>(servico.listar(busca, codIbge, PageRequest.of(page, size)));
    }

    @GetMapping("/{idTrecho}")
    TrechoResposta buscar(@PathVariable Integer idTrecho) {
        return servico.buscar(idTrecho);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TrechoResposta incluir(@Valid @RequestBody TrechoRequisicao dados) {
        return servico.incluir(dados);
    }

    @PutMapping("/{idTrecho}")
    TrechoResposta alterar(@PathVariable Integer idTrecho, @Valid @RequestBody TrechoRequisicao dados) {
        return servico.alterar(idTrecho, dados);
    }

    @DeleteMapping("/{idTrecho}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void excluir(@PathVariable Integer idTrecho) {
        servico.excluir(idTrecho);
    }
}
