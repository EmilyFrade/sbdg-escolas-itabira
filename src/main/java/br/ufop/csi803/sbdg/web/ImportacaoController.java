package br.ufop.csi803.sbdg.web;

import br.ufop.csi803.sbdg.servico.ImportacaoService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ImportacaoController {

    private final ImportacaoService servico;

    @PostMapping(path = "/importacoes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ImportacaoResumo importar(
            @RequestParam(required = false) MultipartFile arquivo,
            @RequestParam(required = false) String camada,
            @RequestParam(required = false) Integer srid,
            @RequestParam(required = false) String fonte) {
        return servico.importar(arquivo, camada, srid, fonte);
    }

    @GetMapping("/importacoes")
    List<ImportacaoResumo> listar() {
        return servico.listar();
    }

    @GetMapping("/importacoes/{id}")
    ImportacaoResumo buscar(@PathVariable Integer id) {
        return servico.buscar(id);
    }

    @GetMapping("/importacoes/{id}/itens")
    PagedModel<ImportacaoItem> itens(
            @PathVariable Integer id,
            @RequestParam(required = false) String situacao,
            @RequestParam(defaultValue = "0") @PositiveOrZero(message = "A página não pode ser negativa.") int page,
            @RequestParam(defaultValue = "20") @Positive(message = "Use pelo menos 1 registro por página.")
            @Max(value = 100, message = "Use no máximo 100 registros por página.") int size) {
        PageRequest pagina = PageRequest.of(page, size);
        return new PagedModel<>(servico.listarItens(id, situacao, pagina));
    }

    @GetMapping(path = "/importacoes/{id}/geometrias", produces = MediaType.APPLICATION_JSON_VALUE)
    String geometrias(@PathVariable Integer id) {
        return servico.geometrias(id);
    }

    @PostMapping("/importacoes/{id}/efetivar")
    ImportacaoResumo efetivar(@PathVariable Integer id) {
        return servico.efetivar(id);
    }

    @PostMapping("/importacoes/{id}/descartar")
    ImportacaoResumo descartar(@PathVariable Integer id) {
        return servico.descartar(id);
    }

    @GetMapping("/fontes")
    List<FonteDado> fontes() {
        return servico.fontes();
    }
}
