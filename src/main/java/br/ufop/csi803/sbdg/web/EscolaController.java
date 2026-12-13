package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.servico.EscolaService;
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
@RequestMapping("/api/escolas")
@RequiredArgsConstructor
public class EscolaController {

    private final EscolaService servico;

    @GetMapping
    PagedModel<EscolaResposta> listar(
            @RequestParam(required = false) String nome,
            @RequestParam(required = false) Integer codIbge,
            @RequestParam(defaultValue = "0") @PositiveOrZero(message = "A página não pode ser negativa.") int page,
            @RequestParam(defaultValue = "20") @Positive(message = "Use pelo menos 1 registro por página.")
            @Max(value = 100, message = "Use no máximo 100 registros por página.") int size) {
        return new PagedModel<>(servico.listar(nome, codIbge, PageRequest.of(page, size)));
    }

    @GetMapping("/{codInep}")
    EscolaResposta buscar(@PathVariable Long codInep) {
        return servico.buscar(codInep);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    EscolaResposta incluir(@Valid @RequestBody EscolaRequisicao dados) {
        return servico.incluir(dados);
    }

    @PutMapping("/{codInep}")
    EscolaResposta alterar(@PathVariable Long codInep, @Valid @RequestBody EscolaRequisicao dados) {
        return servico.alterar(codInep, dados);
    }

    @DeleteMapping("/{codInep}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void excluir(@PathVariable Long codInep) {
        servico.excluir(codInep);
    }
}
